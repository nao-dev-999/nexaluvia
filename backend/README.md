# Backend

Gradle マルチプロジェクトとして core / api / batch を構成する。
基底パッケージ: `test.nexaluvia.ecapi`。
Flyway の SQL はバックエンド側で管理する。実際のパス、依存関係、Gradle Wrapper は環境構築タスクで確定する。
nexaluvia モノレポ内のバックエンド領域として管理する。
