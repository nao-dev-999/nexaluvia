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

## 入力と事前準備
- base: AWS account ID、State bucket、data と同一の bucket prefix、承認済みオフィス CIDR、SFTP 宛先 CIDR、CloudFront サービス SG（導入後）、Secrets Manager ARN マップ。
- data: bucket prefix、Aurora 17 の利用可能なマイナーバージョン、最終スナップショット識別子、事前に安全に作成した Valkey RBAC user group。パスワードを tfvars に置かない。
- app: 検証済み ALB 証明書 ARN、ホスト名（www/admin/api）、承認済み CIDR、コンテナ digest、Secrets Manager ARN マップ。秘密値そのものを入力しない。

## 検証
GitHub Actions は AWS 認証なしで profile の terraform test と、全12 root の init -backend=false / validate を行う。fmt の差分は CI ログに出力する。実環境 plan と apply は対象外。
Terraform / AWS provider は固定バージョン。ローカルの実行環境では Terraform 本体がないため CI で初回検証する。

## 未実装・設計差分（全環境共通、完了扱い不可）
- VPN、VPC Flow Logs、DNS/ACM、CloudFront VPC Origin/OAC・WAF・公開経路。
- IAM の残りの機能別権限、Secrets Manager のリソース作成、既存 AWS アカウント共有リソースの管理。dev と prod が別アカウントであることを確認してから ECR を管理する。既存 ECR は import が必要。
- S3 の用途別アクセス権・ログ配信・GuardDuty・詳細 lifecycle・レプリケーション、WAF ログ用 KMS、KMS ログ配信用ポリシー。
- Aurora 監視・バックアップ・DR、大阪リージョンへのストレージ複製、AWS Backup。
- ECS の FireLens、バッチ・作業・マイグレーション、非 dev のカナリア、停止起動スケジュール、Step Functions、監視/通知、CloudFront/ALB API webhook ルーティング。
- コンテナの実際の環境変数・ヘルスチェック・書き込みディレクトリの適合性、サイズ・料金・AWS 実環境での plan、TFLint/Trivy/Sonar の検証。
- 設計との差分が残るため、現時点で本番稼働できる構成ではない。
