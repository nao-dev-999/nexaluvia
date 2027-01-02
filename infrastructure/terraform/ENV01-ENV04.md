# ENV01–ENV04 Terraform 環境基盤（実装途中・レビュー用）

AWS アカウントへの変更は行っていない。本 PR のコードは設計との差分を解消するまで apply しないこと。

## State と環境
各環境の `envs/<env>/{base,data,app}` を独立した root とし、S3 backend の key を分ける。作成順は base → data → app。
State bucket は事前に管理者が作成し、暗号化・バージョニング・パブリックアクセス遮断・IAM 制限を設定する。
backend.hcl.example を元に Git 管理外で入力する。State に対する読み取りは output のみでなく State 全体へのアクセスを許すため権限を制限する。
同一環境内の各 root で account_id、state_bucket の値を一致させる。AWS provider は account_id を検査する。環境別設定は各 root の terraform.tfvars で明示する。

| 環境 | VPC | NAT | Aurora 台数 | 保持日数 |
|---|---|---:|---:|---:|
| dev | 10.30.0.0/16 | 1 | 1 | 1 |
| test | 10.20.0.0/16 | 1 | 2 | 7 |
| stg | 10.40.0.0/16 | 2 | 1（負荷試験2） | 1 |
| prod | 10.10.0.0/16 | 2 | 2 | 35 |

## 確定した実装方針
- OI-016/017: 内部ALB＋CloudFront VPC Origin、コンテナへはHTTP。全区間TLSの例外。
- OI-018/019/036: 4環境VPNを定義（デフォルト無効）。現行CIDRを採用し、社内ネットワークと重複しないことを構築前に確認。社外管理は社内VPN経由。AWS Client VPNは追加しない。
- OI-020: 現行GitHubを使用。OI-025: Aurora PostgreSQL 17（minorは入力）。OI-029: devの検索1台、他2台・2AZ。OI-031: ARM64。
- OI-030/038: 正式ドメイン・監視通知先は外部入力。OI-037/042/043: 電話サービス、当番、個人情報責任者は後日。

## 入力と事前準備

各 root の `terraform.tfvars.example` を `terraform.tfvars` にコピーし、アカウントID、ARN、承認済みCIDR、DNS名等を実値に置換する。Gitには設定例のみ登録する。設計の既定サイジングを例に明記し、変数にデフォルトを設けず、未入力時はplanを停止する。環境名とbackend keyは従来どおりrootで固定する。既存AWSリソースやStateアドレスはこの変更で変えない。

負荷試験時はstg/data・appそれぞれの `load-test.tfvars.example` を `load-test.tfvars` にコピーし、両rootで `terraform plan -var-file=load-test.tfvars` を使用する（通常のterraform.tfvarsも自動読込）。試験終了後は通常サイジングに戻す。旧 `load_test` は廃止。prod/testの削除保護とprodの停止禁止は入力検証で維持する。

CIの保護されたEnvironmentのTFVARS_JSON/TFVARS_BASE/DATA/APP等も、対応rootの設定例にあるサイジング変数をすべて明示したJSONへ更新すること。旧load_test指定は削除し、stg負荷試験はdata/appの値を明示する。未更新時は必須変数不足でplanが失敗する。ローカルとリリース・ドリフトの設定値を一致させ、変更前後のplan差分をレビューする。


- base: account_id、state_bucket、bucket_prefix、office_cidrs、sftp_cidrs、secret_arns、runtime_db_secret_arns、vpn（enabled=false、顧客GW IP/ASN/許可CIDR等は実値で指定）。VPC暗号化コントロールはmonitorで、利用可否を構築前に確認。VPN有効化前に社内CIDRの重複とBGP広告経路を確認する。
- data: bucket_prefix、Aurora 17 minor、最終スナップショット名、Valkey RBAC user group（事前に安全に作成したID）、distribution_arnとalert_topic_arn（app作成後に実ARNを指定）。パスワードをtfvarsに置かない。
- app: public_zone_id、正式なhosts（www/admin/api）、office_cidrs、viewer_cidrs（非本番の許可送信元IP）、webhook_cidrs（任意）、digest固定のimages、secret_arns、alert_emails（環境別メーリングリスト）、waf_block（falseで観測）、enable_shutdown_schedule（falseで停止）。
- CloudFrontのVPC Origin作成後は、AWSが作る専用SG IDをbaseのcloudfront_sg_idに設定して再反映し、初期のマネージドprefix listを置き換える。
- app作成後、distribution_arn出力をdataの変数に渡して再適用する。S3は実分配ARNを許可するまで非公開のまま。dataのalert_topic_arnにもappのoutputを設定する。DNSの切り替えはこの確認後にpublish_dns=trueとして実施する（初期false）。
- APIとwebhookに異なるターゲットグループを使い、非devのwww/APIは10%・10分、切替後30分のカナリア定義。adminはrolling。ECSのトラフィック制御をTerraformが上書きしないようルールactionの変更検知を除外している。
- バックアップの日次コピー時刻は仮に03:00 JST。環境構築前に運用時間と整合させる。S3レプリカとバックアップvaultの大阪側暗号化にはbaseで作成したレプリカキーを使用する。

- static 退役タグはリリース後7日間の切戻し期間が経過してから付ける。S3 lifecycleの期間はタグ付与時からではなくオブジェクトの作成時から数える。archiveの注文月基準の削除は別途運用設計に従う。

## 検証
GitHub Actions は AWS 認証なしで tfvars 設定例の回帰テストと、全12 root の init -backend=false / validate を行う。fmt -check で未整形の差分を検出する。実環境plan/applyは対象外。
初回CIのIAM条件式の型エラーを、秘密参照専用の独立ポリシーに分離して修正した。旧構成の改修後は12 root validateが成功。整形チェックを追加した最終コミットのCI結果はPRのチェックで確認する。

## ジョブ・監査・ログの追加
- JN0001〜JN0012と手動JN0090は job 定義から生成する。CIで生成差分を検査する。batchのdigest指定時のみ作成。devは手動、testの時刻はtest_job_cron、stg/prodの定期時刻は設計値を使用。enable_job_schedules=false が初期値。ECS起動失敗、終了コード0/1/9、リトライ可否、並列・依存関係を定義。BT0017/BT0021は次期。BT0016の手動再実行は二者承認機能を有効化し、承認を完了した場合のみ可能。
- enable_account_audit=true はdev/prodのみでアカウント単位のCloudTrail・AWS Config・GuardDutyを管理。既存設定は先にimportし、他システムへの影響と管理責任を確認する。GuardDuty/Configは東京、CloudTrailはマルチリージョン。監査バケットはKMS暗号化・バージョニング・公開遮断。
- managed_secret_namesは秘密のメタデータを作り、prodは大阪にレプリカを作る。秘密値はTerraformで管理しない。rotation_lambda_arnsは初期値投入済みのSecretと検証済みのLambdaを指定する場合のみ設定する。
- enable_ecr_replicationはprodのレジストリ設定を専有管理する場合のみ有効化。既存設定との統合が必要。既存タグの遡及レプリケーションは対象外。
- enable_malware_scanは対象S3プレフィックスのGuardDuty Malware Protectionを有効にする。タグがTHREATS_FOUNDのオブジェクトへの読み取りは禁止。スキャン完了前の読み取り制御・通知は別途必要。
- imagesにARM64対応のlog-routerをdigest指定した場合、FireLensでアプリ・ジョブログをサービス別CloudWatch Logsへ送信する。未指定時はawslogs。Fargateの非rootルーター起動、メモリサイズと実イメージは事前に検証する。
- CloudFront標準ログv2は全環境で有効化し、enable_edge_s3_logs=trueでWAFのS3配信を有効化。ログ配信権限・KMS権限を定義し、CloudFrontはcookie、query string、referrerを記録項目に含めない。WAFは既存のredactionを維持。実配信の検証後に切り替える。
- enable_guardduty_alerts=trueはdev/prodで重要度7以上の検知をEventBridge・CloudWatchメトリクス経由でSNSに通知する。監査機能を有効化してからテストする。
- ECSメモリ、ELB自身の5xx、RDSデッドロック、検索空き容量、VPN両系断のアラームを追加。閾値・データ欠損時の運用は環境構築後に調整する。

## 残作業の追加実装
- DNS: dns_resolverで社内VPN経由のinbound/outbound Resolverを2AZに構成。社内DNSサーバーIP、対象ドメイン、社内側の転送設定は構築時に入力。
- 人のIAM: operator_accessでIdentity Centerの5権限セット、環境別グループ割当とGitHub OIDC build/deployロールを作る。既存のIdentity Center管理権限とホームリージョン、GitHub environmentの保護（main限定・本番承認）が必要。infraの変更権限は審査済みcustomer-managed policy（ルートパス）を指定する。DB担当の秘密値は個人タグ一致を必須とする。SCPや緊急ユーザー作成・承認の実運用は情シス側で設定。
- db_rotation: PostgreSQLの単一ユーザーローテーションLambdaをデータ層に追加。API/batch/migration/readonlyのみ、ホスト・DB・ユーザー・Secret ARN固定、TLS verify-full、SCRAM verifier使用。初期値を投入後、ARM64 Python3.13用の検証済みpsycopg layer（/opt/certs/global-bundle.pem にRDS CAを含む）を指定する。baseのrotation_lambda_arnsと二重管理不可。SQL監査ログにverifierが残らないこと、短時間の新規接続失敗をアプリが新しい秘密の再取得・リトライで回復できることを検証してから有効にする。
- job_watch: 5分間隔でScheduler設定とStep Functions実行履歴を照合し、日次・月次の10分前と期限超過、短周期ジョブの期限超過、未起動、heartbeatを監視。テスト環境の時刻・期限は明示入力。DynamoDBで同一期限・同一種別の再通知を抑止する。ジョブネット全体の終了判定であり、個別BTの詳細はbatch_runs実装後に確認。
- accounting_approval: JN0090のBT0016は、IAM認証されたAPIで経理の未取込確認と別Identity Center利用者の承認が揃った場合だけStep Functions callbackを完了。4時間で期限切れ。API出力のconfirm_arn/approve_arnを別々のグループのexecute-api:Invoke権限に割り当てる。承認者が別IDを取得できないよう情シスで管理。callbackトークンはAPI応答に含めない。初期無効。
- FireLens: docker/log-routerのARM64 digestイメージをビルドし、logTypeを分類。未分類・非JSONはapp。分類別CloudWatch Logsは14日・KMS暗号化。ログのS3退避についてはBT0018に必要な絞り込んだ読み書き権限とS3 lifecycleを実装した。BT0018本体（Java）は別WBSのため未実装。バッファ4096行は設定したが、25MBの厳密な上限と障害時の耐久性は実イメージで検証する。
- S3: archive_order_monthsに実際の移行済み注文月を設定すると注文月末+10年で削除。大阪レプリカのlifecycle、公開遮断、平文通信禁止、検知済み脅威の読取禁止、削除マーカーを反映した。WAFはKMSと90日後Deep Archiveへ変更。マルウェア保護有効時はスキャン済みNO_THREATS_FOUND以外の読み取りを禁止し、タグの偽造も禁止。既存オブジェクトが未スキャンなら読めないため事前移行が必要。
- prodのenable_state_replicationは事前構築済みstate bucketのprod/base,data,appのstate prefixを大阪に複製。S3のprefix仕様上.lockも複製するため大阪は通常時にbackendとして使用しない。既存レプリケーション設定のimport、sourceのKMS/バージョニング確認、既存stateの初回コピー・DR手順確認が必要。
- 監査: AWS Config管理ルール5種、S3アカウント公開遮断、GuardDuty ECS runtime monitoring、監査ログ保持を追加。enable_account_auditがアカウント全体に影響するため明示有効化し、既存設定をimportする。
- enable_security_events: マルウェア失敗・検知、Config非準拠、ローテーション失敗、緊急ユーザー操作をSNS通知し、検知画像のCloudFrontキャッシュを無効化する。通知先のメール承認・電話連携は運用側。東京リージョンのイベントのみ。
- デプロイ: 各サービスの新旧ターゲット合算5xx率・ターゲットp95最大値を60秒×2回で判定（APIはwebhook含む）。管理画面rollingには5xxを設定。p95は全リクエスト統合p95ではなくターゲット別最大値。
- 外形監視: test/prodでトップ・商品・管理ログインをHTTP 200＋固定文字でチェック。東京で動かす。商品パスと文字列は構築前に入力。管理ログインはVPC内専用SG経由、S3の結果は31日保持。Singapore側は未実装。
- 業務監視: enable_business_metricsでログのmetric/value契約を用いたMetric Filterと閾値を追加。送信側の各アプリ・バッチには対応イベント出力の実装が必要。ログイン/ブラウザ異常の閾値は2週間の基準値取得後に設定。データ層CPU・メモリ等、ECS台数・ALB異常・証明書期限も追加。
- CIはPython Lambdaロジック単体テスト、生成差分、terraform fmt、tfvars 設定例の回帰テスト、全12 root validate。新規Lambda/Canaryのzipはarchive provider 2.7.1で生成する。AWSに接続するテストは別途。

## 未完・設計との差分
- BT0018を含む業務バッチ本体、業務メトリクスのアプリ側出力、DB認証情報の再取得・接続リトライ、SSM作業タスクの実機接続・監査ログ出力。
- IAM Identity Centerグループ/個人属性・infra用ポリシー・GitHub環境の保護・SCP/緊急ユーザー整備。管理アカウントでの設定は本PRの対象外。運用者のECS/Scheduler更新権限はIAM上フィールド単位で限定できないため、実運用前に操作API/承認による追加制約が必要。
- 通知の高/中重要度の厳密な分離、電話、警告抑制/集約、全監視閾値・予算額、コスト異常・TerraformドリフトのAWS認証付き検査、Singapore外形監視、他リージョン監査、日次ログ退避本体。
- AWSアカウント既存設定・実値確認、DB用Lambda layerのビルド・試験、マルウェア隔離の事前移行、State初回コピー、設計の停止起動順と延長、通知・障害復旧・実環境plan/apply。実環境の稼働は未承認・未検証。

## 運用・残差分の追加実装（第3段階）

- `enable_operator_control`: ec-ops の直接 ECS/Scheduler/Step Functions 更新および PassRole を明示拒否し、環境専用 Lambda の呼出しに限定した。Lambda は `scale`（tfvars の最小〜最大台数）、`schedule`（既存ターゲットとロールを照合した上で有効/無効だけ変更）、`retry`（許可済み BT リスト、対象日、UUID のみ）を処理する。BT0016 は既存の二者承認を経由する。台数変更は一時操作で Auto Scaling が再調整する場合がある。CloudTrail Lambdaデータイベントをoperator-controlに限定して追加。`maintenance`は固定のALBルールを選択しwww/APIだけ503に切替、決済webhookと管理画面は維持する。API先に停止、www先に復旧し、部分失敗は同じ状態への再操作で回復可能。Redisによる画面側のメンテナンス、社内IPのみの事前確認、切替中のCloudFrontキャッシュ動作は別途実機確認。
- `cost_monitor`（dev/prod base）: アカウント単位 AWS Cost Anomaly Detection の日次メール、想定費用比の50%超過を基準とする閾値、AWS Budgets の80/100%通知を定義。予算額・メールは入力値（USD）、初期無効。Budget API の比較条件は GREATER_THAN（境界ちょうどではない）。既存 AWS Services モニター/予算は事前importし、payer/linked account権限・利用可能性を確認する。
- Terraformドリフト: 毎日05:15 JSTのGitHub Actionsを追加。main限定、リポジトリ変数 `TERRAFORM_DRIFT_ENABLED=true`、各環境の保護された `<env>-drift` Environment、変数 `DRIFT_ROLE_ARN`、秘密 `TFVARS_BASE/DATA/APP`（rootごとのJSON）が必要。`operator_access.approved_drift_policy_arn` は管理者が審査した読み取り専用の環境別customer-managed policyを指定する。OIDCと一時ファイルを使用し、planの出力・state・秘密を公開しない。exit 2は差分、exit 1は検査失敗。lockを取得しないためapply時間帯と重ねないこと。GitHub通知を使う。SNS連携は別途通知運用を設定する。
- Singapore: prodの `synthetics.singapore_enabled=true` でtop/productを東京と別に1分間隔、3/3のアラームで監視する。Singapore専用S3/KMS/SNS（31日）を作る。adminは東京VPC限定。メールは両リージョンで購読承認が必要。
- `enable_work_exec=true`（prod app）: workイメージ指定時のみECS Execのクラスタ監査設定を有効化し、KMS暗号化・/ec/prod/work/appにセッションを記録する。ECS Execの要件上workのみroot FSの書込みを許可し、initプロセスを有効化する。イメージにはscript/cat、DBクライアント、RDS CAが必要。個人DB秘密を使い、共用Secretは注入しない。管理者が `work_exec` output の固定task definition/subnets/SGで `--enable-execute-command`、パブリックIPなしで起動し、承認済みDB担当が接続する。作業完了後は管理者が停止。SSM直接StartSessionを拒否する。実機の監査ログ・接続権限テストは必須。
- prodの高・中SNSを分離し、ECS CPU/メモリ70/90%のWarnのみ複合アラームでCritical中の重複を抑制。東京public canary/GuardDuty/一部重大業務アラームを高へ、管理画面外形監視を中へ。電話のサービス・同一通知の1時間抑制・全アラーム横断の厳密な集約は未確定。CloudWatchのservice/data/jobダッシュボードを作成する。
- CloudTrailのS3データイベントはfiles/archive/oplogsに限定して読み書きを記録する。devが非本番共有アカウントを管理する。
- BT0018: Javaの実行入口を追加（他バッチは未実装として終了9）。JST日付、DBアドバイザリロック、batch_runsの異常終了/開始/完了更新、CloudWatch Logsとoperation_logsのGZIP JSON Lines保存、S3再読込件数検証・1回再出力、対象日パスへの上書きを実装。ログの原文はJSON `message` に可逆で保持。操作ログは既存oplogs bucket（Object Lock）、それ以外はlogs。古い日付の誤上書き防止のため対象日を直近13日以内に制限する（14日保持に対し保守的）。一時ファイルを使うためECSの空き容量と単一PUTの5GB上限を負荷試験する。DBのマイグレーション、batchユーザーの権限（batch_runsのSELECT/INSERT/UPDATE、operation_logsのSELECT）、`/opt/certs/global-bundle.pem`、`NEXALUVIA_BATCH_DB_NAME/USER`を投入する。Secret ARNはbaseのruntime_db_secret_arnsから渡し、起動時にAWSCURRENTを取得し接続時の認証失敗を1回再取得する。ユーザー名は環境変数として実値（秘密ではない）を供給する。APIは既存共通ロガーの外部APIイベントからメトリクスを抽出する。バッチのCloudWatch/S3/DB実機試験は未実施。
- 注意: 既存のREADME前半の旧「未実装」記載は段階履歴であり、この節が最新版。前述のバックアップ時刻はcron(0 0 * * ? *) = 09:00 JSTに変更済み。

### 現時点で残るもの
- 各環境のAWS plan/apply/結合試験、正式ドメイン/商品/通知先/予算/認証情報、Identity Center/SCP/緊急ユーザーの組織管理、電話サービスに特有の抑制・全監視の重要度と集約の完全な照合。
- メンテナンス時のRedis切替（第4段階で追加）・停止延長の業務側実装、管理者のworkタスク起動停止運用、AWS Lambda/コンテナイメージの実機試験。
- API DBコネクションプールのSecret再取得（第4段階で追加）、ログイン・ブラウザ・注文・メール送信・外部ファイル等の業務イベントは対応する業務機能の実装と合わせて検証する。BT0018以外の業務バッチ及び共通Spring Batch基盤は別WBS。本PRで全業務処理が稼働することは意味しない。

## CI/CDとの境界（追加）
- アプリ・ジョブのECSタスク定義は旧revisionを有効なまま残す。進行中のStep Functions実行が旧batch revisionで残りのタスクを起動できるよう、同一環境・同一batch familyのrevisionに絞ってRunTaskを許可する。旧revisionの棚卸し・終了済み実行への影響確認・退役は運用手順で管理する。
- dev-buildのOIDCにECRのDescribeImagesを同一の既定リポジトリ範囲で追加。イメージのSHAタグ重複確認とdigest取得に使用する。
- リリース候補の生成は `docker/release/README.md` を参照。管理画面未実装、実環境未構築、AWS用実入力未確定のため自動リリースはまだ有効化しない。

## CICD第2段階
- app rootに非秘密のrelease_contextを追加。ECS task definition、migration専用ネットワーク、静的バケット、現行イメージをデプロイ処理へ渡す。TerraformをECS/Step Functionsの更新元として、保存planによるimage-only変更を段階適用する。
- dev baseでprod-app-release roleに5対象ECRリポジトリの読取を許可するオプションを追加。別アカウントへは同一digestをコピーして照合する。
- app-release/infra-plan/infra-applyのOIDC role・審査済みpolicy attachmentを追加。初期値では作らない。infra planは専用非公開S3 bucketでversionとSHA-256を照合し、prodの独立承認後に同一planをapplyする。実際のAWS・GitHub Environment設定は別途。
- 手順と制約はdocker/release/README.md第2段階を参照。GitHub Actions初期無効、AWS実環境変更なし。

## 環境・API共通の第4段階

- 全4環境で API の DB 接続を必須化する。app root の適用前に data root を適用して Aurora writer / reader endpoint を出力し、マイグレーション終了・ec_api 作成・専用 Secret の設定（base root の runtime_db_secret_arns.api）・runtime IAM の確認を完了する。従来の enable_api_database 変数は不要のため既存の tfvars から削除する。DB接続先は固定の環境別エンドポイントで Secret から変更しない。AWSCURRENT を新規物理接続ごとに取得し、認証拒否 28P01 の場合のみ新しい Secret で1回再接続する。SQLの再実行はしない。
- Writer 10 / Reader 5、固定プール、取得1秒、接続3秒、socket5秒、statement/lock3秒、idle transaction10秒、max lifetime30分、keepalive2分、leak10秒。TLS verify-full、RDS CA、JVM DNS TTL 5秒。JPA validate 起動・明示的な transaction manager と SQLログ用 DataSource を構成する。Reader はAP0002/AP0003の顧客向け処理が transaction 開始前に `CustomerReadRouting.read` で選択する基盤のみ（各APIの業務実装時に接続する）。デフォルトはWriter。すべてのreadOnly transactionをReaderに振り分けない。
- 1 APIタスクあたり同時処理200（healthを除く同期Servlet処理）、超過時E0008/503、例外時もpermitを解放。非同期Servletを導入する場合は完了時のpermit解放に改修する。DBプール利用率・待機数を15秒、DBロック待機数・凍結XID年齢を60秒間隔で実測してJSONに出力。pg_stat_activity の全セッションの待機情報を監視するには `pg_read_all_stats` 等の必要最小権限を確認する（権限付与は実施していない）。取得に失敗した値は0にしない。既存の監視メトリクス契約と入場制限開始イベントを一致させ、business alarmの復旧通知を追加。
- `screen_maintenance_secret_arn` を専用 Secret ARN に設定すると VPC内の専用Lambdaを作成し、`{"enabled":true}` / `{"enabled":false}` のみ受け付ける。固定キー `ec:maintenance:enabled` に1/0を設定。Secret は data KMS key で暗号化された JSON（username=maintenance-operator, password）とする。このRedisユーザーのACLは当該キーのSETに限定する。APIの専用Redisユーザー、wwwのadmission Redisユーザーに同キーのGETを追加し、無制限なアクセス権を付与しない。API secret_arns に SPRING_DATA_REDIS_USERNAME / SPRING_DATA_REDIS_PASSWORD、www に ADMISSION_REDIS_URL（rediss://）を渡す。API/ショップは有効時503、Redis障害時は画面制御だけfail-open。管理専用ルート、webhook、healthは対象外で、共有認証logout/refreshは維持する。ALBによる全体メンテナンスは別機能。ec-opsは専用Lambda呼出しのみ許可しCloudTrailデータイベントを記録する。
- 実機で確認する項目: Secrets Managerローテーション境界・JPA全マッピング・コネクション切断/滞留・Readerレプリカ遅延、RedisユーザーACL、Lambda/VPC/TLS、CloudFrontキャッシュ/社内IP事前確認、実ログのCloudWatchメトリクスとSNS復旧通知。初期無効、AWS apply未実施。ログイン/注文/ブラウザ/メール等の未実装業務イベント、停止延長や通知集約、BT0018以外の業務バッチは残る。

- Lambda VPC attachmentに必要なEC2 ENI操作はAWSの必要権限に従い全リソースを対象とするが、東京リージョンに限定し、Lambdaコードへの権限の継承を `lambda:SourceFunctionArn` で明示拒否する。Secretは同一環境アカウントのみ。SonarCloudのIAMワイルドカード指摘はAWSの必須権限・明示Deny・実機の権限検証を踏まえてレビューする（抑止設定は行わない）。

## サービス別モジュールへの構成変更（A案）

- `modules/` は AWS サービス単位（vpc、security-group、alb、ecs、rds、s3 等）に分割し、環境別の設定値を扱う profile は廃止し、各 root の terraform.tfvars に移す。S3/IAM 等の異なる責務はサービス名＋接尾辞とする。
- 各モジュールは main.tf、variables.tf、outputs.tf、locals.tf、versions.tf を分離し、データ参照は data.tf に配置する。該当する定義がないファイルは空とする。
- dev/test/stg/prod の base/data/app の12 State、backend key、root のモジュール名・output 契約を維持する。共通の組み立ては envs/_shared 配下へ移し、AWS リソースの直接定義は置かない。
- 既存292リソース定義の旧アドレスから新しい子モジュールへの moved ブロックを用意した。元の明示的な依存関係を維持するために一部 terraform_data を追加する（AWS リソースではない）。State 移行前の image-only リリースは禁止し、初回インフラ plan でアドレス移動・依存用 State 追加以外の意図しない差分（特に削除・再作成）がないことを全 root で確認してから承認する。
- ジョブ定義生成パスとリリース時の ECS/Step Functions アドレス判定を新構成に合わせる。AWS plan/apply は未実施。

## Sonar 指摘に対する追加修正

- DB rotation Lambda: AWS が VPC ENI 管理に要求する6アクションは Resource=* を維持し、東京リージョンかつ Lambda 関数コード由来ではない呼出しに限定する。関数自身の ARN に対する ENI 操作の明示 Deny を追加する。実環境で ENI 作成・削除とローテーションを確認する。
- S3 gateway endpoint: アプリケーション用バケットへのアクセスは同一 AWS アカウントの主体に制限する。Gateway endpoint の Principal=* は AWS 仕様上必要。ECR レイヤー取得は AWS 管理の東京リージョンの starport bucket に対する GetObject のみ許可し、当該 VPC と HTTPS に限定する。バケットポリシー自体の公開許可ではない。ECS image pull とアプリの S3 アクセスは実環境で確認する。
- リリース manifest 生成は標準入力・標準出力、リリース実行は検証済みの固定ファイル release-candidate.json を用いる。CLI で任意のファイルパスを指定できないようにした。ECR 昇格の commit/digest/アカウント/サービス名を再検査し、Docker オプションとイメージの境界を明示する。
- ECS デプロイ待機と経理二者承認の関数を分割し、テストを追加。承認状態遷移と失敗時停止の条件は維持する。AWS への apply は未実施。

## Sonar ログ設定・Python保守性の追加対応

- S3: 東京・大阪・シンガポールそれぞれの同一アカウントに、責務別の専用サーバーアクセスログ保存先を作成する。S3の仕様に従いSSE-S3、公開遮断、所有者強制、HTTPS強制、送信元アカウントと対象bucket ARNを限定したログ配信ポリシー、365日保持を設定する。ログ保存先自身はアクセスログの再帰配信を避けるため対象外（Sonarレビュー対象）。アクセスログはベストエフォートであり、既存CloudTrail監査の代替ではない。アクセスログにはオブジェクトキー等が含まれるため、閲覧権限を監査担当に限定する。保存期間は運用時に確認する。
- S3のHTTPS強制と既存マルウェア制御をS3モジュールに集約。IAMモジュールにあるマルウェアロールは維持する。既存バケットを作り直さない。
- API Gateway承認API: 有効な環境のみCloudWatch Logs（KMS暗号化・365日保持）にアクセスメタデータを出力する。リクエスト本文や認証トークンは記録しない。
- CloudFront: 標準ログv2は全環境で有効化（既存Stateアドレスを維持）。Cookie、クエリ文字列、Refererを除く。旧logging_configは追加しない（ユーザー承認A、Sonarレビュー対象）。ログ配信の実機検証とKMS/バケット権限確認が必要。
- OpenSearch: FGAC有効、内部ユーザーDB無効、専用管理IAMロールARN（search_master_user_arn）をdata rootの必須入力とする。管理ロールは同一アカウントで、API/batchロールとは別にする。アクセスポリシーに専用管理ロールを加え、OpenSearch用CloudWatch Logs（KMS暗号化・365日保持）にAUDIT_LOGSを配信する。管理作業用work SGから検索HTTPSを許可するが、IAMの権限付与は行わない。承認済み管理ロールを使うVPC内管理端末が必要。
- FGACは一度有効にすると無効に戻せないため、既存ドメインの場合は移行計画、停止時間・切戻し手順を事前承認すること。アプリ起動前に専用管理ロールでAPI/batch IAMロールを用途・indexごとの最小権限にマッピングし、Security設定で監査ログを有効化する（AWSの2段階手順）。リクエスト本文・機密検索語の出力は避ける設定を確認する。管理ロールARNの実値、実indexの権限、VPC管理経路および実ログ出力は運用時の必須確認事項。
- Python: インフラplan/apply、リリースplan許可判定、DB rotation、ジョブ監視、オペレーター制御を責務別に分割し定数化。既存の許可条件や順序を維持。AWS applyは未実施。
