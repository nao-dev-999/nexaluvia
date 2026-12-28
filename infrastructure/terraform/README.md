# Terraform

方式設計に従い、modules と envs の構成を実装タスクで作成する。環境ごとに状態を分離し、base / data / app のレイヤーを区別する。
nexaluvia モノレポ内に配置する。アプリ反映・インフラ plan/apply のワークフロー、環境承認、IAM ロールを用途別に分ける。外部 PR に AWS 認証情報を渡さない。
この段階では terraform apply を実行しない。
