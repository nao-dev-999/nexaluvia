# ローカル開発環境（Windows / WSL2）

現在実装済みの Nexaluvia を、実 AWS アカウントや AWS 認証情報を使わずに起動するための開発専用環境です。
本番・開発AWS向けTerraform、デプロイ用Dockerfile、IAM、TLS、DB認証情報ローテーションの設定は変更しません。

## 前提

- Docker Engine と Docker Compose v2（Windowsでは Rancher Desktopの Moby / dockerd 等）
- 初回はコンテナイメージ、Gradle / npmの依存関係を取得できるインターネット接続
- OpenSearch用に十分なメモリと、DockerのLinux VM側で `vm.max_map_count >= 262144` を用意する
- ローカルの既存DBやRedis、既存の接続先を流用しないこと

## 起動

リポジトリルートから実行します。

```bash
cp docker/local/.env.example docker/local/.env
# docker/local/.env の POSTGRES_PASSWORD にローカル専用の任意のパスワードを設定
docker compose --env-file docker/local/.env -f docker/compose-local.yml up -d --build
docker compose --env-file docker/local/.env -f docker/compose-local.yml ps -a
```

PowerShellでは `cp` を `Copy-Item` に置き換えます。
DBのパスワードは初回起動時に設定されます。既存のローカルDBボリュームを保持した状態で.envの値だけを変更してもDB側の値は変更されません。
.envはGitの管理対象外です。

初回はイメージ作成とFlywayによるマイグレーションに時間がかかります。
migrateコンテナの終了コードが0になった後、APIが起動します。

| サービス | ホスト側の接続先 | 用途 |
| --- | --- | --- |
| shop | http://127.0.0.1:3000 | Next.js（現時点では初期画面） |
| API | http://127.0.0.1:8080/v1/categories | AP0003 カテゴリ取得（BFFヘッダー必須） |
| PostgreSQL 17 | 127.0.0.1:5432 | Aurora代替 |
| Redis 7.2 | 127.0.0.1:6379 | ElastiCache代替 |
| LocalStack | http://127.0.0.1:4566 | S3 / CloudWatch Logsのローカル代替 |
| OpenSearch 3.0.0 | http://127.0.0.1:9200 | Kuromoji付き商品検索検証 |

ポートが競合する場合は .env の LOCAL_*_PORT を変更します。コンテナ間のポートは固定です。
すべての公開ポートは127.0.0.1に限定しています。
ローカルDBは管理用のec_migrationユーザーを共用し、ローカルのみTLSなしで接続します。AWS環境のセキュリティ検証に代えるものではありません。

## 起動後の確認

```bash
curl --fail http://127.0.0.1:3000/health
curl --fail -H "X-Client-Ip: 127.0.0.1" http://127.0.0.1:8080/v1/categories
curl --fail http://127.0.0.1:9200/_cluster/health
docker compose --env-file docker/local/.env -f docker/compose-local.yml exec redis redis-cli ping
docker compose --env-file docker/local/.env -f docker/compose-local.yml exec localstack awslocal s3 ls --region ap-northeast-1
```

Windows PowerShellでは `curl.exe` を使用してください。APIの直接確認では既存のBFF前提を満たすため X-Client-Ip を明示します（ローカル検証時のみ）。
初期データは登録しないためカテゴリAPIは通常 `{"items":[]}` を返します。起動直後に接続エラーの場合は少し待って再試行してください。

## バッチ BT0018（ログアーカイブ）

バッチは常時起動しません。明示的に実行します。

```bash
docker compose --env-file docker/local/.env -f docker/compose-local.yml run --rm --build batch --batch-id BT0018
docker compose --env-file docker/local/.env -f docker/compose-local.yml exec localstack awslocal s3 ls s3://nexaluvia-local-logs --recursive --region ap-northeast-1
```

ローカル実行では固定のCompose内ホスト、ダミーのAWS認証情報およびローカルバケットを使用します。
LocalStackに初期化済みの空ロググループを作るため、実ログを投入しない場合は空のgzipファイルをアーカイブします。
Docker Logsは自動的にはLocalStack CloudWatch Logsに転送されません。
LocalStackのデータはコンテナ再作成時に消える場合があります。DBのデータは専用ボリュームに保存されます。

## 停止・ログ確認

```bash
docker compose --env-file docker/local/.env -f docker/compose-local.yml logs -f api
docker compose --env-file docker/local/.env -f docker/compose-local.yml down
```

`down` はDBボリュームを保持します。DBを初期化したい場合のみ、ローカルデータが消えることを確認して `down -v` を実行します。
既存の docker/compose-db.yml（DBテスト用）とは別のComposeプロジェクト・ボリュームを利用します。

## 適用範囲と制約

- APIの認証・認可、Redisセッション、入力制御等の実装は既存どおり。認証プロバイダー未実装のためログインを模擬して通過させることはしません。
- 商品検索・S3ファイル管理・KMS・メール送信等は未接続の業務処理があるため、代替環境を用意しても未実装機能そのものは動作しません。
- SES（メール送信）、決済、SFTP、EventBridge、Step Functions、WAF、CloudFront、ALB等は今回の対象外です。実AWS利用時のIAM・暗号化・TLS・性能は別途検証が必要です。
- ローカル用途のコンテナタグは固定メジャー等を利用します。AWSリリースのダイジェスト固定ルールは変更しません。
