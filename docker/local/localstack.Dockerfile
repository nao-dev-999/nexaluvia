FROM localstack/localstack:3.8.1
COPY --chmod=0755 docker/local/init-aws.sh /etc/localstack/init/ready.d/10-nexaluvia.sh
