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

## 第2段階：昇格・反映ワークフロー（初期無効）

Release candidateは、frontend/adminが実装された後に同じ手順でadminもビルド・検査し、全5種類のdigestが揃ったときだけcomplete=trueとなる。manifestは90日間のrun artifactとして保存する。未完成のmanifestはApp releaseからAWSアクセスせずに終了する。候補生成時にbackend CI成功、型検査、テスト、npm audit、Trivyが必要。

- App releaseは候補runのartifactをGitHub APIで照合し、同一manifestでtest→stg→prodの順に進む。手動実行でも成功済みの候補run IDだけ指定できる。prodは独立レビュアーの承認、自己承認禁止、管理者バイパス禁止とmain限定Environmentが必要（APIで設定を確認。取得できない場合は停止）。
- test/stgは非本番共通ECR、prodはSkopeo（事前審査済みdigest）で非本番ECRから本番ECRへ同一digestをコピーする。元と先のcommitタグ/digestを照合し、異なる既存タグは上書きしない。既存ECRポリシーはimport・統合後にdev baseのrelease_prod_account_idを設定する。prod側の対象roleを先に作る。
- AWS認証は保護Environment専用のec-ENV-github-app-release role。operator_access.approved_app_release_policy_arnに、審査済み・同一環境専用policyを設定する。Terraform stateのapp read/writeとlock、base/data state read、必要なDescribe/List、ECS register/update（同一環境family/roles/cluster）、migrationのみRunTask/DescribeTasks、対象jobnetのUpdateStateMachine、www静的バケットprefixのListBucket/Head/Get/Put、ECR read（prodのみ指定source/targetとpush）、KMS必要最小限の権限を設定する。広範なAdministratorAccessは使用しない。アプリroleではSecret取得、IAM新規作成・権限付与等を明示禁止する。
- TerraformをECS/Step Functionsの構成管理元に維持。既設app rootのrelease_context出力を取得し、現在のimagesを起点に変更する。初回構築はinfra手順で全サービスとmigration/batchのタスクを準備する。構成差分、実環境drift、既存デプロイ中、未構築サービス、想定外resource actionは停止する。
- migration imageだけTerraformの保存planで更新し、同一環境の専用private Fargateタスク（public IP無効）を起動。終了コード0かつEssentialContainerExitedを確認するまで先に進まない。clientTokenは環境・commitから固定し、再実行時は実行履歴を確認する。Flywayが排他・適用済みmigration管理を行う。タイムアウト時の強制停止/再実行は行わない。
- wwwイメージを実行せずに .next/static を抽出してS3のwww/_next/static/へ配置。SHA-256 checksumと条件付きPUTで既存キーの更新を拒否。旧版は削除しない。既存のchecksum非対応オブジェクトは運用者が照合・移行する。管理画面は既存設計通り自コンテナから静的ファイル配信。
- API→www→admin→batchを順に反映。各stageはTerraform plan JSONで対象task definitionのimage差分と依存service/jobnetだけを許可し、検査した保存planをapplyする。native ECSカナリア・rolling deploymentのSUCCESSFULと対象revision、稼働数を確認後に次stageへ進む。最後にwww/APIのHTTPS /healthを確認する。注文・管理画面などの業務結合試験追加は別途必要。runnerからの接続制限は実環境で確認する。
- 異常時は後続stageを中断し、ECS標準のalarm/circuit breaker rollbackを利用する。全サービスの一括自動巻戻しは行わない（途中適用やdriftによる二次障害を防ぐ）。過去の完全な候補run IDを指定する手動rollbackはDBのdowngradeとmigrationを行わず、アプリイメージを再反映する。native rollback後のTerraform stateと実機不一致は調査・整合後に実施。30分以内の復旧時間は未検証。
- repo変数 APP_RELEASE_ENABLED=true、RELEASE_SOURCE_ACCOUNT、各Environment test/stg/prod-app-releaseのAPP_RELEASE_ROLE_ARN、TFVARS_APP（secret）、prodのみSKOPEO_IMAGEが必要。GitHub Environmentが保護されていない/必要なAPI権限がない場合は停止させる。
- release・infra・driftはapp root単位の共通concurrency groupを使う。手動Terraform作業との競合は禁止。appのimagesはrelease_contextから引き継ぐ。

## Infrastructure release（初期無効）

mainのworkflow_dispatchで環境とbase/data/appを選択し、依存順に実行する。plan roleとapply roleを分け、operator_access.approved_infra_ci_policy_arnsのplan/applyに審査済みpolicyを指定。AWSアカウント内に**専用**の非公開S3 plan bucket（バージョニング必須、SSE-KMS、TLS必須、適切な短期保持、IAM・KMS制限）を事前構築する。plan roleは状態読取・lock操作と当該plan prefixの書込み、リソース読取のみ。apply roleは同じrootの状態とplan version読取り、審査済みinfra更新権限に制限する。

planは変更アドレスと操作だけをrun summaryに記載。保存plan本体は公開artifactにしない。S3 object version・SHA-256・account/backend/bucket/KMS/commit/runのscopeを一致させた同一planだけをapply。prodはEnvironmentで独立レビュアー・自己承認禁止・管理者バイパス禁止を確認。レビュアーはplan bucketへの正規アクセスで保存planを取得し、内容を非公開で確認してから承認する。非本番もEnvironmentに承認を設定できる。削除・置換は明示入力がない限り拒否する。stateの変更でstale planになった場合はTerraformが拒否し、再計画が必要。実環境plan/applyは未実施。

repo変数 INFRA_RELEASE_ENABLED=true、各Environment ENV-infra-plan / ENV-infra-applyにAWS_ACCOUNT_ID、STATE_BUCKET、PLAN_BUCKET、PLAN_KMS_KEY_ARN、INFRA_ROLE_ARN、plan側にTFVARS_BASE/DATA/APPのsecretが必要。plan bucket/KMSは実値および必要な権限の審査が先。TFLint/Trivy IaCのPRチェックはTERRAFORM_IAC_SCAN_ENABLED=true、TFLINT_IMAGE/TRIVY_IMAGEに承認digestを設定すると有効化される（初期無効）。

前節の「未実装・次のリリース工程」は実装履歴であり、第2段階が最新。実機によるECR移送、Flyway、ECSカナリア、S3、Terraform plan/apply、脆弱性scannerの動作確認、管理画面本体・業務結合検証は残作業。
