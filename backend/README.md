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
この段階では空のアプリケーション基盤であり、DB接続、APIエンドポイント、認証の実装、バッチジョブ、Flyway、OpenAPI は未実装。バッチの起動は誤実行防止のため失敗させる。API を公開・デプロイする段階ではない。
ArchUnit は現在存在するモジュールの依存方向を確認する。Controller と Service の規則は該当クラスが追加されてから実際の検証対象となる。
