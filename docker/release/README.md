# CI/CD：リリース候補の生成（CICD 作業中）

既存Backend CIがmainへのpushで成功した場合のみ、Release candidateが同じコミットを対象に動作する。
PRはリリース用スクリプトの検証のみ。AWSアクセスなし。実AWSの変更はこの段階では行わない。

## 実装
- API、batch、migration、wwwの4イメージを専用DockerfileでARM64ビルドする。Java 25 / Node 24、非root。
- migrationはFlyway専用クラスと依存ライブラリをGradleで配布用にまとめ、Gradleを実行環境に持ち込まない。
- RDS CAはAWS公式配布元から取得し、事前承認したSHA-256と照合する。
- ビルド中にfrontendの型・テスト・ビルド、npm audit（本番依存）、承認済みdigestのTrivyで4イメージのHIGH/CRITICAL検査を実施する。検査失敗ならpublishしない。
- dev-build環境のOIDCで一時認証。ECRのタグは40桁のcommit SHAを使用し、既存タグは上書きしない。全4イメージのdigestを取得した場合のみ候補manifestを生成する。GitHub Actionsのrun summaryに記録（管理画面未実装のためcomplete=false）。
- push途中で失敗した場合は不完全な候補として取り扱い、同じSHAのタグを自動削除しない。運用者が内容・未使用を確認するまで再実行を止める。

## 有効化条件（現時点のデフォルトは無効）
- リポジトリ変数 RELEASE_CANDIDATE_ENABLED=true。
- GitHub Environment dev-build はmain限定。許可者・ブランチ制限を構成する。OIDC providerとec-dev-github-build role、ECRリポジトリを準備する。
- Environment変数 BUILD_ROLE_ARN、JAVA_RUNTIME_IMAGE、NODE_RUNTIME_IMAGE、TRIVY_IMAGE、RDS_CA_SHA256 を審査済み値で設定。ベース・スキャナはARM64対応のdigest参照を指定する。
- GitHub ARM64 runnerでのビルド・DB CA・readonly root filesystemでの起動、ECRへの実pushとTrivy DB取得を事前検証する。
- 本ワークフローはTrustStore/依存ネットワーク/スキャナDBが取得できない場合も失敗とする。公開された候補には認証情報・設定ファイルを含めない。

## 未実装・次のリリース工程
管理画面（admin）が未実装のため、全サービスを揃えたrelease manifestは生成しない。
同じdigestを共有非本番アカウントから本番アカウントへ移送して照合し、環境ごとの昇格を一回だけ行う工程は未実装。
マイグレーションの専用ECSタスク実行と終了0の確認、S3静的ファイル配置、ECS API/www/adminの更新・カナリア結果確認、batch Step Functionsのrevision切替、検証/stgの結合試験、prodの承認・ロールバック、監査記録は別途実装・実環境検証が必要。
TerraformはPRでfmt/validate/test、日次読み取り専用driftを実装済み。tflint/TrivyのIaC検証、承認後に同じ保存planを反映するワークフローは残作業（plan/stateに秘密が含まれるため通常artifactに保管しない）。
Terraformが所有するECS/Step Functions定義をアプリデプロイから別経路で上書きしてはならない。責任範囲を確定してから自動反映を有効にする。
