# 顧客向けフロントエンド：入場制限（GATE01〜GATE03）

Next.js 16 / React 19 / TypeScript / Node.js 24。安定版を開発開始時の依存関係として固定し、
package-lock.json を使用する。管理画面や個別業務画面の構築は本PRの対象外。
トップは初期構成確認用、/health は入場制限除外。

## 起動と検証

```sh
npm ci --ignore-scripts
npm run typecheck
npm run build
npm test
npm start
```

Redis統合テストを含める場合は、隔離したローカルRedis (127.0.0.1:6379) を起動して
`NEXALUVIA_TEST_REDIS=true npm test` とする。DB 14/15 の入場制限キーを作成・削除するため、
既存のデータを持つRedisには接続しない。GitHub Actionsで隔離Redisを使用する。

## GATE01 人数の計測（NF-021 / IN-013）

- shopのProxyで画面表示・操作を確認。別アプリの管理画面には適用しない。
- visitIdは32バイトの乱数をbase64urlで表現し、ドメイン未指定のSecure/HttpOnly/SameSite=Lax Cookieに格納。
- Redisのソート済みセットで最後に操作した日時を保持。Redis TIME、古い訪問の除去・人数の計測・上限判定・登録を一つのLuaスクリプトで行う。
- 既に入場した訪問、カート保持、注文手続き中の訪問は上限に達しても許可する。
- BFFはカート・注文処理が確定した後に、Proxyが上書きした内部ヘッダのvisitIdと、
  サーバーが確認した状態の残存有効期間（秒）で `updateProtection(admissionStore, id, "cart" | "checkout", seconds)`
  を呼ぶ。カートが空・注文手続き終了時は0で消す。ブラウザの値を直接信頼しない。
  カート・注文の個別BFFが未実装のため、この呼び出しは後続。保護に独立した有効期限を付けることで
  放棄された保護情報が無期限に残らないようにする。期間は個別状態に従い、固定値を設けない。
- 画像等は /images、/assets、/styles、/_next に配置し、管理・外部連携・webhooks・/healthとともに除外する。
  実際の静的ファイル配信経路、CloudFrontのキャッシュ無効化（入場制限を通る動的経路）、
  Next.js直通を禁止する経路構成はインフラ統合時に確認する。

## GATE02 案内の表示

新規訪問が上限に達するとHTTP 503、Retry-After: 30、no-storeを返す。
通常のGET画面遷移は混雑案内（番号待ちなし）を元のURLのまま返し、
meta refreshで30秒ごとに再評価する。URLをHTMLに埋め込まない。
非GET/RSC/API要求は503 JSONを返して操作の自動再送は行わない。
個別BFF・画面で503のハンドリングが必要。カート保持中・注文手続き中の保護マーク連携と
負荷テスト、ブラウザの自動復帰の連結テストは後続。

## GATE03 設定と通知

サーバーの環境変数 ADMISSION_REDIS_URL で接続先を指定する（本番はTLS、秘密情報は環境注入）。
接続できない、制限設定が不正/未設定、Redis処理に失敗した場合は設計どおり入場制限のみ解除し、
値や接続先を含まないWARNを出す。認証や業務上の制限には影響させない。
接続・コマンド待ち各1秒は暫定値で、負荷テストで確認する。

運用担当がRedisのハッシュ `shop:{admission}:settings` に
`limit`（正の整数、実測で決定）と `windowSeconds`（正の整数、未設定時300秒）を設定する。
再起動不要。840人という目標を制限値として固定しない。
すべての関連キーに同一ハッシュタグを付ける。現時点では単一Redisエンドポイントへの接続。
クラスタモード等、実ElastiCache接続、監視設定・通知先・権限、負荷試験は後続。

上限で新規訪問を最初に拒否したとき、Redisの共有フラグで開始を検出し、
JSONログの `AdmissionControlStartedCount: 1` を1回出す。
再評価で人数が上限未満となるとフラグが解除される。
AL-61のCloudWatch Logsメトリクスフィルター、AL-43のアラーム・運用担当への通知は
インフラ構築時に接続する。Redis更新とプロセスログの原子性はないため、
プロセス停止や通信途絶でイベントが欠落する可能性はある。
