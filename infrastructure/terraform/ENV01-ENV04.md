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

## 未実装・設計差分（全環境共通、完了扱い不可）
- 社内DNSフォワーダー/Route 53 Resolver、セキュリティグループ切替及びOAC許可の実環境検証。
- IAMの運用者・リリース権限、Secrets Managerのリソース作成・ローテーション・大阪コピー、GuardDuty/Config/CloudTrailのアカウント単位管理。devとprodが別アカウントであることを確認してからECRを管理する。既存ECRはimportが必要。
- S3の注文月を基準としたarchive期限・レプリカlifecycle、GuardDuty Malware Protection、CloudFrontログ、WAFログS3配信（現在はus-east-1のCloudWatch Logsで1年間保存、ヘッダー等をredact）、KMSログ配信用ポリシー、State/ECRの大阪コピー、レプリカbucketの詳細lifecycle/ポリシー。
- ECS FireLens、ジョブ単位Step Functions・業務スケジュール（batch/migration/workのタスク定義はdigest入力時に作成）、アプリ環境変数・全ヘルスチェックの実機適合確認。
- ALB全体の5xx率/遅延をカナリア停止条件としたためサービス別判定は未実装。CloudWatch業務メトリクス・Synthetics・VPN・データ層監視（CPU/接続・cache・search赤以外）・GuardDuty通知の残り、停止起動順・延長の実環境検証。
- TFLint/Trivy/Sonar、実環境plan、障害時復旧・カナリアの切戻し試験。設計との差分が残るため、現時点で本番稼働できる構成ではない。
