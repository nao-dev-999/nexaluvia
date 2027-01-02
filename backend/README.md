# Backend

Gradle マルチプロジェクト。基底パッケージは `com.nexaluvia`。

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

## API 設定

- 共通設定は `api/src/main/resources/application.yml`（Tomcat、シャットダウン、HikariCP、JPA、Redis、メッセージ、ログ）に集約する。
- Tomcat のアクセスログは既存の構造化アクセスログとの重複を避けるため無効化する。Tomcat の接続開始待ち・Keep-Alive・シャットダウン待ち時間は性能検証で見直す。
- APIタスク単位で `nexaluvia.api.max-concurrent-requests` の上限を共有する（通常API・Webhook）。ヘルスチェックは対象外。
- エラーメッセージは Spring Boot の MessageSource（`api-errors.properties`、UTF-8、システムロケールへのフォールバックなし）で取得し、MVC例外応答とフィルター応答で同じBeanを利用する。
- DataSource は常時有効とし、Writer / Reader のルーティングと SQL ログ、Secrets Manager による認証情報取得は Java で行う。DB接続設定・接続・スキーマ検証に失敗した場合は API を起動しない。
- 実環境の DB 接続先は `DB_WRITER_URL` / `DB_READER_URL`（ホスト名）、Secret ARN は `DB_SECRET_ID` を注入する。必要に応じて従来の `DB_WRITER_POOL_SIZE` / `DB_READER_POOL_SIZE` で上書きできる。
- ローカル開発は `application-local-development.yml` で各プールを2接続にする。固定の Compose 用 DB 接続先と `LOCAL_DB_PASSWORD` を使用する。
- JPA は `spring.jpa.hibernate.ddl-auto: validate` のみ許可する。スキーマ変更は Flyway の独立実行で行う。
- Redis は Spring Boot の自動構成を使用する。接続先、TLS、必要な認証情報は `SPRING_DATA_REDIS_HOST` / `SPRING_DATA_REDIS_SSL_ENABLED` / `SPRING_DATA_REDIS_USERNAME` / `SPRING_DATA_REDIS_PASSWORD` で注入する。セッションを有効にする `redis-session` プロファイルおよび AWS の既存有効化条件はこの設定整理では変更しない。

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
通常の実行・取得・更新ではJDBC実行ごとにJSONログを出す。
`sql` はアプリが組み立てた信頼済みSQLの診断用文字列とし、バインド値・文字列/数値/真偽値リテラル・コメントを出さない。
引用符付き識別子も伏せ字化する。想定外の書式・複文・8,192文字超・曖昧なエスケープを含む場合はnullとする。
動的な識別子に利用者入力を連結してはならない。PreparedStatementのバッチは共通SQL、StatementのバッチはSQLをnullとする。
`sqlSequence` は同期HTTPリクエスト単位で1から採番する。実行開始順であり、結果の読み取り順やログ出力順とは異なり得る。
リクエストの終了/例外時にスコープを復元し、スコープ外はnullとする。非同期・バッチのスコープ連携は後続。
SELECTの件数はResultSetで実際に読み取った行数であり、途中で閉じた場合は読み取った分のみ。
SQL実行時間（`elapsedMs`）はJDBCのexecute開始から復帰まで。
`fetchElapsedMs` は結果を返すResultSetのJDBCメソッド呼び出し（close/getStatementを除く）の経過時間を累計し、
ミリ秒に変換する。アプリ側の行間の処理/待機は含めず、結果セットがなければnull。WARN閾値は既存のelapsedMsのみで判定する。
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

## COM0005 ファイル送受信・CSV共通部品

- `BatchCsv`: バッチの非引用CSV（UTF-8、BOMなし、LF、カンマ区切り）。ヘッダ、
  文字コード、行数、空ファイルの可否を確認する。処理前に全体を `validate` し、
  変更されない同じ入力を開き直して `readRows` で1行ずつ処理する。
  項目数・項目値の異常行処理と、項目別の区切り文字置換は個別バッチで行う。
  人が開く帳票向け書き出しではBOMと数式対策を適用する。
- `BatchFileTransfer`: 完了マーカー付きの受信、未処理控えの再利用、doneへの移動、
  送信控えの保存、.tmpで送信、全ファイルのサイズ照合、リネーム、単一.end作成を行う。
  送信済みマーカーが存在する場合は再送しない（倉庫はdoneも確認）。
  DB反映後に呼び出し元が明示的に控えをsentへ移す。
  SFTP接続の選択、ポーリング、リトライ間隔・期限、BT0006のinvalid処理、
  BT0016の前回pending停止判定、倉庫側done移動、DB更新・コミットは個別バッチの責務。
- `CsvImportStorage`: 検証済みのAPI取込原本を、元のファイル名を使わずに
  import/products または import/prices へ保存する。APIの受け口・入力CSVの解析、
  上限設定、エラー行・お知らせファイルの命名・取得は後続。

`FileStorage` と `SftpFileClient` は接続の境界。実SDK/SSH実装、
認証・ホスト鍵検証、IAM/KMS、外部連携ログ、接続設定・タイムアウトは後続。
テストはメモリ上の代替実装と一時ファイルで実施し、実AWS/SFTPに接続しない。
S3キーはバケット相対で先頭スラッシュを付けない。送受信共通部品は
個別バッチの二重実行防止ロック下で使用すること。

## AUTH01 パスワードの保存

`PasswordService` は Spring Security の DelegatingPasswordEncoder と bcrypt を使う。
新規・再設定（AP0021/AP0027）では会員8〜64文字、管理者12〜64文字の半角英数字を含む
ASCII文字を検証し、漏えい確認後にランダムソルト入りの {bcrypt} ハッシュだけを返す。
違反・漏えい検出はE4004、計算枠の空き待ち超過はE0008。
既定の強さ10、同時4、空き待ち1秒は暫定設計値で、性能検証で見直す。
インスタンスはAPIプロセスで一つ共有し、DBトランザクションの外で呼ぶ。

AP0023からは、有効な本人がいない場合に保存ハッシュをnullで渡し、ダミー比較を行う。
ログインには新規条件を適用しない。古い強さの対応済みbcryptは、全認証要素を
確認後に `upgradeAfterAuthentication` で再照合・再ハッシュし、呼び出し元が更新する。
未知の方式やプレフィックスなしハッシュは認証せず、ダミー比較する。
現行システムの実ハッシュ形式・移行可否はPoC待ち。確認後に対応方式を明示登録する。
AP0060の未設定管理者は `disabledCredentialHash` を使用し、元のランダム値を返さない。

`HibpPasswordChecker` は Spring RestClient による範囲検索（SHA-1先頭5文字、Add-Padding）と
接続/応答タイムアウト・同時2・空き待ち0.5秒を設定する。Spring Security 7.1標準の
HaveIBeenPwnedRestApiPasswordChecker は通信障害をfalseとして扱い例外をログ出力するため、
設計上のWARN継続・非漏えいの区別を満たすため直接通信アダプターを採用した。
利用可否の承認が残っているため自動Bean登録せず、実サービス通信は行わない。
相手に接続できない等の設計済みフォールバックの場合はWARNを記録して登録を継続する。
入力値・ハッシュ・外部応答はログに出さない。テストではHTTPをモックする。
アカウントDBへの組み込み、連続失敗ロック、TOTP、トークン、セッション管理は後続。

## AUTH02 アカウントロック

AP0023 の会員・管理者の連続失敗回数を主DBで管理する。10回で30分ロック、
ロック中は正しい認証結果でもE4002、回数・期限を変えない。期限到達（同時刻を含む）で
回数・期限を初期化する。認証成功で0、管理者OTP未入力時は回数を増減せず、
OTP不一致はE4005（10回目ではE4002）。存在しない・無効な主体はE4001。

`LoginLockService.beginAttempt` で事前判定し、bcrypt/MFA検証はDBトランザクション外で行う。
`completeAttempt` で行ロック取得後に状態と認証情報取得時のversionを再確認し、
結果を確定する。戻り値のエラーをAPI側で返す（トランザクション内で例外にして回数を
ロールバックしない）。セッション作成はAUTHENTICATEDの場合だけ。
アカウント変更後の古い認証結果は受理しない。ロック待ち3秒超過はE0008。
会員・管理者のJPA EntityとSpring Data JPA Repositoryを使用する。
行ロックは @Lock(PESSIMISTIC_WRITE)、失敗回数・ロック日時のみの更新は
@Modifying の native query で監査日時・主体を入れてversionを変更しない。
通常Entity更新ではロック用カラムを更新対象から除外する。明示更新後は対象Entityだけをrefreshし、
ほかの管理中Entityをdetachしない。JpaTransactionManagerと同じEntityManagerFactoryを使用する。
AP0027/AP0060の再設定はパスワード変更と同一の書き込みトランザクションで
`resetAfterPasswordChange` を使用する。API組み込み・セッション、TOTPの検証と再使用防止は後続。
会員テーブルを新規Flyway移行で追加（既存の管理者テーブルは変更なし）。


## AUTH03 ログイン状態

Redis Session を使う構成は `redis-session` プロファイルで有効化する。
会員は30日、管理者は30分のアイドル有効期限。cookieは別名、Secure、HttpOnly、
SameSite=Lax/Strict。ログイン成功後に旧セッションを破棄し、検証済みIDと権限だけ保存する。
会員・管理者間のcookie入れ替えを拒否する。共通認証経路で両cookieを転送しないこと。
RedisのTLS・接続先、BFFとの境界、個別APIからのログイン・ログアウト・全失効、
更新処理やRedis障害時の応答整合性、実ElastiCacheでの検証は後続。
CIは隔離Redisを起動し、JSON保存・取得、索引によるセッション失効、OTP再使用防止を検証する。

## AUTH04 多要素認証

`TotpService` は6桁・30秒・前後1ステップのTOTPを検証する。
同一OTPはRedis SET NX（90秒）で再使用防止する。シークレットはKMS暗号文のみ保存する。
KMSキー、AWS認証情報はデプロイ構成で指定し、実KMS接続・暗号文255文字以内の実測、
QR表示、AP0023/AP0060/AP0027への組み込みは後続。外部処理はDBトランザクション外で行う。

## AUTH05 確認と再設定のリンク

`AuthTokenService` は32バイトの乱数をBase64URLで返し、SHA-256のハッシュのみDBに保存する。
メール確認24時間、再設定30分、有効期限到達・使用済み・用途違いはE4003。
発行と消費は呼び出し元の書き込みトランザクションが必須。行ロックで二重消費を防ぎ、
再発行時は同一主体・同一用途の旧トークンを使用済みにする。
リンクは設定済みHTTPS画面URLのフラグメントにトークンを付ける。
個別APIでの会員登録/状態更新、再設定、メールキュー、IP制限、監査、
セッション失効、ロック競合のE0008変換、外部サービス連携は後続対応。

## 商品検索共通部品（SEARCH01〜SEARCH03）

- BT0005 の検索用データ作成部分：`ProductSearchSource` は公開商品候補を商品ID昇順・最大1,000件・基準日時で取得する。関連テーブルはまとめて読み、祖先カテゴリとBR-002の有効価格（セール優先）を解決した detached record を返す。DBトランザクションはページ取得の終了時に閉じる。
- `ProductSearchProjector` は販売中SKUと有効価格から商品単位のドキュメントを作成する。色・サイズ・カテゴリは重複を取り除く。
- `ProductSearchRebuilder` は BT0005 のアドバイザリロック取得後に呼ぶ。新世代は実行開始日時（JST）の `products_YYYYMMDDHHMMSS`、参照名は `products`。同一秒や時刻逆行による衝突は上書きしない。
- 登録は商品IDを文書IDにした冪等なbulk、1,000件以内、再試行可能な失敗時は30秒間隔で最大3回の再試行。件数検証・現行件数の90%以下の拒否（B0501）・一括エイリアス切り替え・直前世代保持を実施する。
- 初回の0件は許容する。既存世代ありの場合は仕様の「90%以下」を厳密に適用する（既存も0件なら0件は拒否）。切り替えの成否が不明な場合は新世代を残し、次回ロック下で確認する。切り替え後の古い世代削除失敗は結果の `cleanupFailures` に返す。
- batch側の `AwsSearchTransport` はIAM認証（SigV4 / es）、HTTPS、Apache HttpClient 5 / RestClient、接続数10、待機0.5秒・接続1秒・応答2秒、自動再試行なし。coreにHTTP層を持ち込まない。呼び出し元が資格情報プロバイダと接続先を注入し、トランスポートをクローズする。
- 1 shard / 1 replica、Kuromoji（暫定設計）。CIはローカルのOpenSearch 3.0.0で日本語・全半角英数字・bulk冪等性・エイリアス切り替えを検証する。本番のOpenSearchバージョン、辞書・精度・性能は未決事項に従って別途確定する。
- この共通部品はDBアクセスの具体化、BT0005ジョブ・実行履歴・サイトマップ、AP0001検索条件やフォールバック、外部API実行ログ連携、AWS構築・本番接続を含まない。後続タスクで接続する。

### チェックアウトの見積もり（AP0012 / AP0013 / AP0014 / AP0020）

- 会員はセッションの会員IDを優先し、ゲストは既存の cartId Cookie でカートを特定する。クーポン適用・解除は会員専用。
- AP0013 は最新の価格・有効在庫をDBから取得し、クーポン → 送料判定 → ポイント → 税の順で見積もる。DB更新・在庫引当・クーポン消費・ポイント消費は行わない。
- AP0013 と AP0020 は共通の送料判定を使う。AP0015 でも同じ金額計算と SHA-256 の見積もりハッシュを使用すること。金額は合計を long で計算する。
- AP0014 は決済クライアントの可用性と同じプロセス内サーキットブレーカーの状態を参照する。
- 設定値は下記環境変数で上書きできる。AWSでは各環境の app/terraform.tfvars の checkout に設定してECSのタスク定義を更新する。ローカルでは docker/local/.env に設定する。
  - CHECKOUT_STANDARD_FEE: 550
  - CHECKOUT_REMOTE_FEE: 1100
  - CHECKOUT_FREE_THRESHOLD: 5000
  - CHECKOUT_TAX_RATE: 10
  - CHECKOUT_OKINAWA_POSTAL_PREFIXES: 900,901,902,903,904,905,906,907
  - CHECKOUT_REMOTE_POSTAL_PREFIXES: デフォルトは空。郵便番号7桁または1〜6桁の前方一致をカンマ区切りで指定する。沖縄以外の離島の実一覧は運用時に登録すること。先頭の0は保持する。


### 注文確定（AP0015）

- POST /v1/orders。元カートのロックと二重送信防止キーの一意制約、決済待ち注文の元カートIDに対する部分一意索引で注文を保護する。決済待ち中はカート更新も拒否する。
- 在庫・クーポン・ポイント・注文を同じトランザクションで確保し、コミット後にIF0001の与信を1回依頼する。成功/明示失敗の反映は別のトランザクション。通信結果不明では補償せず状態10を維持する。
- 決済の実接続仕様は未確定のため、カード決済はデフォルト停止。ローカル開発プロファイルでのみ `CHECKOUT_PAYMENT_MOCK_ENABLED=true` が有効になる。テスト用トークン: `mock-success`、`mock-decline`、`mock-challenge`、`mock-timeout`、`mock-unavailable`。実決済・課金は発生しない。本人認証のURLは検証用のダミーで実際の3Dセキュア画面ではない。決済結果受信・未決済照会（AP0019/BT0008）は後続タスク。
- 非会員の規約の現行版は `CHECKOUT_TERMS_VERSION` で指定する（未設定の場合、非会員の確定は受け付けない）。
- 都道府県対応表はUTF-8、ヘッダなし、郵便番号7桁と都道府県名をカンマで区切ったCSV（例: `1000001,東京都`）。`CHECKOUT_POSTAL_PREFECTURE_FILE` に実行環境の絶対パスを設定する。未登録郵便番号は確認待ちにする。ローカルComposeは `docker/local/checkout/` を読み取り専用でマウントする。実データの用意・配布とAWS環境へのファイル配備は運用時に行う。
- 営業日除外日は `CHECKOUT_HOLIDAYS` にISO日付をカンマ区切りで設定する。土日と指定日を除外し、次の営業日の日本時間正午を確認期限とする。
- 要確認閾値は `CHECKOUT_REVIEW_AMOUNT`（デフォルト100000円）、`CHECKOUT_REVIEW_COUNT`（デフォルト3件/時）。規約・郵便番号・休日の実データはリポジトリ外で管理する。
