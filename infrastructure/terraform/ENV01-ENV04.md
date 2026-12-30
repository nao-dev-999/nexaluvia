# ENV01–ENV04 Terraform 環境基盤（実装途中・レビュー用）

AWS アカウントへの変更は行っていない。本 PR のコードは設計との差分を解消するまで apply しないこと。

## State と環境
各環境の `envs/<env>/{base,data,app}` を独立した root とし、S3 backend の key を分ける。作成順は base → data → app。
State bucket は事前に管理者が作成し、暗号化・バージョニング・パブリックアクセス遮断・IAM 制限を設定する。
backend.hcl.example を元に Git 管理外で入力する。State に対する読み取りは output のみでなく State 全体へのアクセスを許すため権限を制限する。
同一環境内の各 root で account_id、state_bucket、load_test の値を一致させる。AWS provider は account_id を検査する。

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
- base: account_id、state_bucket、bucket_prefix、office_cidrs、sftp_cidrs、secret_arns、runtime_db_secret_arns、vpn（enabled=false、顧客GW IP/ASN/許可CIDR等は実値で指定）。VPC暗号化コントロールはmonitorで、利用可否を構築前に確認。VPN有効化前に社内CIDRの重複とBGP広告経路を確認する。
- data: bucket_prefix、Aurora 17 minor、最終スナップショット名、Valkey RBAC user group（事前に安全に作成したID）、distribution_arnとalert_topic_arn（app作成後に実ARNを指定）。パスワードをtfvarsに置かない。
- app: public_zone_id、正式なhosts（www/admin/api）、office_cidrs、viewer_cidrs（非本番の許可送信元IP）、webhook_cidrs（任意）、digest固定のimages、secret_arns、alert_emails（環境別メーリングリスト）、waf_block（falseで観測）、enable_shutdown_schedule（falseで停止）。
- CloudFrontのVPC Origin作成後は、AWSが作る専用SG IDをbaseのcloudfront_sg_idに設定して再反映し、初期のマネージドprefix listを置き換える。
- app作成後、distribution_arn出力をdataの変数に渡して再適用する。S3は実分配ARNを許可するまで非公開のまま。dataのalert_topic_arnにもappのoutputを設定する。DNSの切り替えはこの確認後にpublish_dns=trueとして実施する（初期false）。
- APIとwebhookに異なるターゲットグループを使い、非devのwww/APIは10%・10分、切替後30分のカナリア定義。adminはrolling。ECSのトラフィック制御をTerraformが上書きしないようルールactionの変更検知を除外している。
- バックアップの日次コピー時刻は仮に03:00 JST。環境構築前に運用時間と整合させる。S3レプリカとバックアップvaultの大阪側暗号化にはbaseで作成したレプリカキーを使用する。

- static 退役タグはリリース後7日間の切戻し期間が経過してから付ける。S3 lifecycleの期間はタグ付与時からではなくオブジェクトの作成時から数える。archiveの注文月基準の削除は別途運用設計に従う。

## 検証
GitHub Actions は AWS 認証なしで profile の terraform test と、全12 root の init -backend=false / validate を行う。fmt -check で未整形の差分を検出する。実環境plan/applyは対象外。
初回CIのIAM条件式の型エラーを、秘密参照専用の独立ポリシーに分離して修正した。改修後はprofile test・12 root validateが成功。整形チェックを追加した最終コミットのCI結果はPRのチェックで確認する。

## ジョブ・監査・ログの追加
- JN0001〜JN0012と手動JN0090は job 定義から生成する。CIで生成差分を検査する。batchのdigest指定時のみ作成。devは手動、testの時刻はtest_job_cron、stg/prodの定期時刻は設計値を使用。enable_job_schedules=false が初期値。ECS起動失敗、終了コード0/1/9、リトライ可否、並列・依存関係を定義。BT0017/BT0021は次期。BT0016の手動再実行は承認機構完成まで禁止。
- enable_account_audit=true はdev/prodのみでアカウント単位のCloudTrail・AWS Config・GuardDutyを管理。既存設定は先にimportし、他システムへの影響と管理責任を確認する。GuardDuty/Configは東京、CloudTrailはマルチリージョン。監査バケットはKMS暗号化・バージョニング・公開遮断。
- managed_secret_namesは秘密のメタデータを作り、prodは大阪にレプリカを作る。秘密値はTerraformで管理しない。rotation_lambda_arnsは初期値投入済みのSecretと検証済みのLambdaを指定する場合のみ設定する。
- enable_ecr_replicationはprodのレジストリ設定を専有管理する場合のみ有効化。既存設定との統合が必要。既存タグの遡及レプリケーションは対象外。
- enable_malware_scanは対象S3プレフィックスのGuardDuty Malware Protectionを有効にする。タグがTHREATS_FOUNDのオブジェクトへの読み取りは禁止。スキャン完了前の読み取り制御・通知は別途必要。
- imagesにARM64対応のlog-routerをdigest指定した場合、FireLensでアプリ・ジョブログをサービス別CloudWatch Logsへ送信する。未指定時はawslogs。Fargateの非rootルーター起動、メモリサイズと実イメージは事前に検証する。
- enable_edge_s3_logs=trueでCloudFront標準ログv2とWAFのS3配信を有効化。ログ配信権限・KMS権限を定義し、CloudFrontはcookie、query string、referrerを記録項目に含めない。WAFは既存のredactionを維持。実配信の検証後に切り替える。
- enable_guardduty_alerts=trueはdev/prodで重要度7以上の検知をEventBridge・CloudWatchメトリクス経由でSNSに通知する。監査機能を有効化してからテストする。
- ECSメモリ、ELB自身の5xx、RDSデッドロック、検索空き容量、VPN両系断のアラームを追加。閾値・データ欠損時の運用は環境構築後に調整する。

## 未実装・設計差分（完了扱い不可）
- 社内DNSフォワーダー/Route 53 Resolver、SG切替及びOAC許可の実環境検証。
- IAM運用者・リリース権限、実際のSecrets Manager初期値/ローテーションLambda、GuardDuty通知の実動作・他リージョンのConfig/GuardDuty、既存監査設定との統合。
- S3注文月基準archive期限・レプリカlifecycle、CloudFront/WAFのS3実配信確認、State大阪コピー、ログ詳細分類・S3アーカイブ、マルウェアスキャン完了前の隔離。
- 業務バッチアプリ本体・ジョブ期限監視Lambda・BT0016承認ワークフロー、ECS/Step Functions実行結果の検証、アプリ環境変数・ヘルスチェック実機確認。
- サービス別カナリア停止条件、CloudWatch業務メトリクス・Synthetics・残りの監視項目、停止起動順・延長の実環境検証。
- TFLint/Trivy/Sonar、実環境plan、障害時復旧・カナリア切戻し試験。設計差分が残るため、本番稼働できる構成ではない。
