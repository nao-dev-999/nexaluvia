# Backend

Gradle マルチプロジェクト。基底パッケージは `test.nexaluvia.ecapi`。

| モジュール | 責務 |
| --- | --- |
| core | 共通業務処理、JPA Entity・Repository、将来の Client |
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
APIエンドポイント、認証の実装、バッチジョブ、OpenAPI は未実装。バッチの起動は誤実行防止のため失敗させる。API を公開・デプロイする段階ではない。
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
初回は商品・カテゴリ・商品画像・規格・商品カテゴリ・在庫・価格の7テーブルを実装する。カテゴリ以外の JPA Entity/Repository、残るテーブル、AWS実環境のマイグレーション用イメージは未実装。
CI は毎回使い捨てのローカルDBを起動し、Flyway の検証、外部キー・部分一意索引・在庫制約のテストを行う。

## AP0003 カテゴリ取得（DB取得ロジック）

共通の監査カラムを持つ Entity、カテゴリの読み取り専用 Repository、顧客向け・管理向けの一覧取得ロジックを追加する。
論理削除された行は JPA の SQL 制限で除外する。顧客向けでは無効な祖先や欠落・循環した親を持つ行も公開しない。
親ID、表示順、カテゴリIDの昇順（親IDの未設定は PostgreSQL の昇順既定と同様に末尾）で返す。
通常の単体テストと、使い捨て PostgreSQL 上の JPA スキーマ照合・取得テストを CI で実行する。

この段階では API 接続や公開は行わない。認証された管理者の判定、顧客向け5分キャッシュ、読み取り・書き込み用の接続先の切り替え、共通フィルター、監査情報の自動設定の有効化は後続で実装する。

## 共通DB・外部連携ログ

JPA用のDataSourceを `SqlLoggingDataSource` で包み、Spring DataのRepositoryFactoryに
`RepositorySqlContext` を登録する。現在はカテゴリ取得のPostgreSQL検証でこの構成を使用する。
通常の実行・取得・更新ではJDBC実行ごとにJSONログを出し、SQL文とパラメータは出さない。
SELECTの件数はResultSetで実際に読み取った行数であり、途中で閉じた場合は読み取った分のみ。
SQL実行時間はJDBCのexecute開始から復帰まで。カーソルの後続取得時間は別途考慮が必要。
JDBCバッチは実行単位の集計であり、個別SQL単位のログ・複数結果・明示的な想定済み制約違反の分類は後続対応。
Repositoryの外で実行されたSQLにはsqlIdを付けない。実行時のデータソース構成はAPI接続時に組み込む。

外部Clientは1試行につき `ExternalCallLog.execute` を利用する。決済の与信・取消・返金のみstart/endを出す。
リトライの判断はClientの責務。ログには許可された外部コードと検証済みの取引IDだけを渡し、
通信内容、例外のメッセージ、認証情報は渡さない。外部Client自体は未実装であり、実通信は行わない。

## 業務状態変更・管理者操作ログ

業務状態変更のINFOは `BusinessAppLog.afterCommit` に固定イベントと業務IDを渡し、
DBコミット後だけ出力する。DBを使わないログイン・ログアウトは操作の成功後に
`completedSessionEvent` を呼ぶ。要求やEntityをそのまま出さない。

操作ログのDBテーブルと外部キーのため管理者テーブルを追加する。管理者アカウントや初期パスワードは登録しない。
JPA接続構成を作るときに `OperationAuditContext` を明示的にimportし、
`OperationAuditService` をトランザクション管理の対象Beanとして登録する。
更新操作は既存の書き込みトランザクション内で `recordMutation` を呼び、記録できなければ同じトランザクションを取り消す。
ログイン・個人情報の閲覧は `recordStandalone` で書き込みを確定してから応答する。
操作した管理者ID・接続元は検証済みの認証/入力から渡す。ログインとパスワード設定の対象は本人の管理者IDとする。
会員検索は検索条件の項目名と総件数のみ保存する。その他は検証済みの業務ID、コードを渡す。
現時点では共通部品の実PostgreSQL検証のみ。管理者認証、個別APIからの呼び出し、共通AuditorAwareの全API対応、
実環境のDB権限分離、ログの長期保存と削除は後続で実装する。

## 共通WARNログ・個人情報マスク

APIのアクセスログと同じ計測値で目標応答時間超過をWARNとして記録する。
基本は1秒、AP0015/AP0017/AP0051/AP0052/AP0063は3秒を厳密に超えた場合に出す。
最大応答時間による打ち切りとは別の機能であり、処理結果・HTTPステータスは変更しない。
APIが特定できないリクエストやヘルスチェックは対象外。
ElastiCache、OpenSearch、漏えいパスワード確認で設計済みの継続処理を選んだ場合は
`ApplicationWarningLog.continuedAfterFailure` を呼ぶ。実Clientの接続・フォールバックは後続。
WARNに例外のメッセージ・原因の値・入力値は記録しない。

`PersonalInformationMask.email` は対応する形式のメールの先頭1文字とドメインだけを残す。
不正・未対応形式や他の個人情報は全体を隠す。値の種類が明確な場合だけ使い、
任意の文字列・例外メッセージをマスクして安全だとみなさない。
既存ログでは入力値自体を出さない方針を維持する。個別APIでの利用は後続。

## COM0004 送信メールの登録

`MailQueueService.enqueue` は検証済みの宛先・メール種別（ML0001〜ML0008）・
差し込み値（JSONオブジェクト）・処理主体・共通日時を受け取り、送信待ちの
`ec.mail_queue` に登録する。呼び出し元の書き込みトランザクションが必須で、
登録失敗は呼び出し元に伝播し、業務更新と同時にロールバックする。
JPA構成には `OperationAuditContext` をimportしてサービスをBean登録する。

宛先・差し込み値はログに出さない。テンプレートごとの必須項目確認、文面生成、
送信、再送、認証リンクの消去はBT0014の責務であり、この段階では未実装。
個別API・バッチからの呼び出し、実環境の権限・運用設計は後続対応。
