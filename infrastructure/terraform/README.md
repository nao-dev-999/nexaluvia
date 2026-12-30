# Terraform

環境ごとに State を分離し、base / data / app のレイヤーを区別する。
nexaluvia モノレポ内に配置する。アプリ反映・インフラ plan/apply のワークフロー、環境承認、IAM ロールを用途別に分ける。外部 PR に AWS 認証情報を渡さない。

- `modules/<service>/`: AWS サービス単位の子モジュール。main.tf（リソース）、variables.tf、outputs.tf、locals.tf、versions.tf、必要に応じて data.tf を分離する。同一サービスでも責務が異なる場合は接尾辞で区別する（例: s3-app、s3-audit）。
- `envs/<env>/{base,data,app}/`: dev/test/stg/prod の12個の独立した root。
- `envs/_shared/`: root 間で共通の組み立て、既存 output 契約および State 移行用 moved ブロック。直接 apply しない。
- 詳細と前提条件は [ENV01-ENV04.md](ENV01-ENV04.md) を参照する。

この段階では terraform apply を実行しない。
