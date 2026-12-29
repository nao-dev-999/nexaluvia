# Backend

Gradle マルチプロジェクト。基底パッケージは `test.nexaluvia.ecapi`。

| モジュール | 責務 |
| --- | --- |
| core | 共通業務処理、将来の JPA Entity・Repository・Client |
| api | Spring Boot API、認証・認可 |
| batch | Spring Batch によるバッチ処理 |

## 開発環境

- JDK 25
- Gradle Wrapper 9.6.1（公式配布物の SHA-256 を固定）
- Spring Boot 4.1.3（BOM で依存関係の版を管理）
- Spotless 8.12.0、ArchUnit 1.4.1、JUnit Jupiter

WSL / Linux:

```bash
cd backend
./gradlew clean build
```

Windows PowerShell:

```powershell
cd backend
.\gradlew.bat clean build
```

書式修正は `./gradlew spotlessApply`、検査は `./gradlew spotlessCheck`。
この段階では空のアプリケーション基盤であり、APIエンドポイント、認証の実装、バッチジョブ、JPA、OpenAPI は未実装。バッチの起動は誤実行防止のため失敗させる。API を公開・デプロイする段階ではない。
ArchUnit は現在存在するモジュールの依存方向を確認する。Controller と Service の規則は該当クラスが追加されてから実際の検証対象となる。

## DB 開発基盤

PostgreSQL 17 は設計上の仮値に合わせたローカル・CI 用です。AWS の Aurora バージョンは未確定。
Docker Compose ではローカル専用の migration ユーザーを作成します。実環境の役割分離・TLS・ECS タスクは別途実装します。API・batch から Flyway は自動起動しません。

WSL / Linux（リポジトリルートから）:

```bash
export POSTGRES_PASSWORD="$(openssl rand -hex 24)"
docker compose -f docker/compose-db.yml up -d --wait
export NEXALUVIA_MIGRATION_JDBC_URL=jdbc:postgresql://127.0.0.1:5432/nexaluvia
export NEXALUVIA_MIGRATION_USER=ec_migration
export NEXALUVIA_MIGRATION_PASSWORD="$POSTGRES_PASSWORD"
cd backend
./gradlew :core:migrateDatabase
./gradlew :core:dbTest
```

テストは専用の空DBで実行する。既存のローカルボリュームを使用する場合は、初期化時のパスワードを使用すること。
SQLは `core/src/migration/resources/db/migration/` に置く。実行済みのファイルは変更せず、日時を付けた新しいバージョンを追加する。
初回は商品・カテゴリ・商品画像・規格・商品カテゴリ・在庫・価格の7テーブルを実装する。JPA Entity/Repository、残るテーブル、AWS実環境のマイグレーション用イメージは未実装。
CI は毎回使い捨てのローカルDBを起動し、Flyway の検証、外部キー・部分一意索引・在庫制約のテストを行う。
