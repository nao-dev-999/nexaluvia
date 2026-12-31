# Nexaluvia 開発ルール

## 1. 作業の前提
- 要件定義、方式設計、基本設計、未決事項一覧、WBS を確認してから対象タスクに着手する。設計原本はリポジトリ外で管理する。
- 詳細設計工程は設けない。設計不足・矛盾・未決事項を推測で確定しない。影響範囲を示し、必要な確認・設計変更を先に行う。
- WBS の開発工程には製造・構築と単体テスト・検証を含む。連結テスト以降とは区別する。
- 対象の WBS ID、API ID（AP）、画面 ID（SC）、バッチ ID（BT）、関連設計書を確認して、対象外の変更を混ぜない。
- 実装・単体テスト・レビューは別々に実績を記録する。未実施のテストや未承認のレビューを完了にしない。

## 2. 技術・設計
- Java 25 / Spring Boot 4.1 / Spring Security 7.1 / Spring Batch 6 / Spring Data JPA。版は設計に従い、導入時に入手可能性と互換性を確かめる。勝手に別の版へ変更しない。
- 単一リポジトリ nexaluvia（モノレポ）を採用する。backend/、frontend/、infrastructure/terraform/ に分け、CI とデプロイの権限は用途別に分離する。
- Gradle マルチプロジェクトの core、api、batch を使用する。基底パッケージは test.nexaluvia.ecapi。
- api と batch は core に依存する。core は api/batch に依存しない。Controller → Service → Repository/Client の一方向を守り、ArchUnit で検証する。
- core: entity、repository、client、service、constant、exception、component。共有業務処理は core に集約する。
- api: config、filter、security、controller.customer、controller.admin、controller.webhook、service、exception。
- batch: config、job、service、common。ジョブ間の直接依存を避ける。
- DTO は record を使う。Controller は入力・応答の変換と Service 呼び出しに限定し、Entity を直接返さない。Service に HTTP/Cookie/Session の責務を持ち込まない。
- 取得は読み取り専用トランザクションを原則とする。更新、排他、監査情報、例外、ログの詳細は方式設計に従う。
- システムの固定ID（AP、IF、BT、SC、FN、ML、RP、JN、COM、E、V、Q、I、S、B）は接頭辞＋数字4桁（ゼロ埋め、ハイフンなし）とする。WBS・要件管理ID、外部サービス固有のコード、業務データの値はこの規則の対象外。ヘルスチェックの内部識別子 HEALTH はAPI IDではない。
- 日時は Instant、日付は LocalDate を基本とする。
- フロントは Next.js App Router、React、TypeScript。顧客向けと管理画面は別アプリ、共通部品は共有。OpenAPI から型を生成し、API 設計との整合を確認する。
- OpenAPI は backend/openapi/openapi.yaml で手動管理し、API 設計書を正とする。Java に OpenAPI 専用アノテーションを記述しない。API 変更時は YAML、実装、契約テスト、フロントの生成型を同時に更新する。
- PostgreSQL / Flyway。スキーマと移行手順は DB 設計に従う。移行済み SQL は変更せず、新しい移行で修正する。アプリ起動時の本番マイグレーションは行わない。
- AWS / Terraform。構成、監視、ジョブ、デプロイは個別方式・基本設計の範囲で実装する。許可なくクラウドリソースの作成・変更・削除は行わない。

## 3. Git とレビュー
- トランクベース開発を採用する。長期ブランチは main のみとし、develop は作らない。feature/<ID>-<概要> または fix/<ID>-<概要> を main から作成し、短期間で PR を通して統合・削除する。
- 初回の空リポジトリ初期化を除き、main に直接 push しない。force push 禁止。
- 1コミット1目的。feat/fix/refactor/test/docs/chore 等の接頭辞と目的を記載する。
- PR に目的、WBS/設計 ID、変更点、検証結果、未確認事項を記載する。非公開設計書の URL は公開リポジトリに記載しない。
- ビルド、書式（Spotless）、単体テスト、ArchUnit、DB 移行検証、OpenAPI 互換性、秘密情報チェック等、適用対象の CI 検証を通す。未実装の CI を成功扱いしない。
- レビュー承認と必要な CI が揃ってから squash merge。決済・在庫・認証・DB は特に慎重にレビューする。
- モノレポの変更範囲に応じて関連領域を検証する。共有部品・API契約の変更は影響先も含める。アプリ反映・Terraform plan/apply はワークフロー、環境承認、最小権限 IAM ロールで分離し、外部 PR には AWS 認証情報を渡さない。

## 4. 安全性
- 公開リポジトリに実データ、個人情報、秘密鍵、パスワード、トークン、AWS アカウント情報、機密の設計文書・URL を登録しない。
- テストは架空データと安全なモックを使う。外部決済や配送等を実際に呼び出す前に承認を得る。
- 秘密値は実行環境で注入する。Terraform state に秘密を含めない。
- セキュリティを弱めてテストを通さない。エラーを隠さない。

## 5. 完了条件
- 対象設計・WBS との一致、実装、正常系・異常系・境界値のテスト、必要なビルド・静的検査を確認する。
- 実行できなかったコマンド・テストは理由とともに明記する。
- 指摘修正とレビュー承認を確認してマージする。WBS は確認できた実績だけ更新する。
