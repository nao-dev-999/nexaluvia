# Nexaluvia

学習・技術検証を目的とする EC サイト開発プロジェクトです。

## 開発方針

- 既存の方式設計・基本設計を正とし、詳細設計工程は設けない。
- WBS の成果物単位で実装・単体テスト・レビューを行う。
- 実装に先立ち、関連設計と未決事項を確認する。
- 開発用のサンプルデータは架空のものとし、秘密情報はコミットしない。

## リポジトリ・ブランチ構成

モノレポ / トランクベース開発を採用します。

- `backend/`: core、api、batch、Flyway
- `frontend/`: shop、admin、shared
- `infrastructure/terraform/`: Terraform
- `main`: 唯一の長期ブランチ。作業ブランチから PR・レビューを経て統合します。

## 技術構成

| 領域 | 技術 |
| --- | --- |
| バックエンド | Java 25、Spring Boot 4.1、Spring Security 7.1、Spring Data JPA、Gradle |
| バッチ | Spring Batch 6 |
| フロントエンド | Next.js (App Router)、React、TypeScript |
| DB | Aurora PostgreSQL、Flyway |
| インフラ | AWS、Terraform |
| CI/CD | GitHub Actions |

記載バージョンは設計上の指定です。実際の依存関係の解決・互換性確認は環境構築時に実施します。

## 現在の状態

初期セットアップ段階です。アプリケーション、DB、AWS の実装・動作確認は未着手です。

## 開発ルール

詳細は[AGENTS.md](AGENTS.md) を参照してください。設計書原本は別途管理します。

## Local development

- [ローカル開発環境 / Docker Compose](docs/local-development.md)
