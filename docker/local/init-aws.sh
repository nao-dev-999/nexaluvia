#!/bin/sh
set -eu
export AWS_DEFAULT_REGION=ap-northeast-1

for bucket in nexaluvia-local-logs nexaluvia-local-oplogs nexaluvia-local-assets; do
    if ! awslocal s3api head-bucket --bucket "$bucket" >/dev/null 2>&1; then
        awslocal s3api create-bucket --bucket "$bucket" --create-bucket-configuration LocationConstraint=ap-northeast-1
    fi
done

for suffix in www/access www/app admin/access admin/app api/access api/app api/external api/db batch/app batch/external batch/db; do
    group="/ec/local/$suffix"
    if [ "$(awslocal logs describe-log-groups --log-group-name-prefix "$group" --query "logGroups[?logGroupName=='$group'].logGroupName | length(@)" --output text)" = "0" ]; then
        awslocal logs create-log-group --log-group-name "$group"
    fi
done
group="/aws/rds/cluster/ec-local/postgresql"
if [ "$(awslocal logs describe-log-groups --log-group-name-prefix "$group" --query "logGroups[?logGroupName=='$group'].logGroupName | length(@)" --output text)" = "0" ]; then
    awslocal logs create-log-group --log-group-name "$group"
fi
