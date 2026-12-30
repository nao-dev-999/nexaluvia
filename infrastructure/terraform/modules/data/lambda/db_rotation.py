"""Secrets Manager single-user Aurora PostgreSQL rotation with TLS verification."""
import json
import os


def secret_value(client, arn, stage, token=None):
    kwargs = {"SecretId": arn, "VersionStage": stage}
    if token:
        kwargs["VersionId"] = token
    return json.loads(client.get_secret_value(**kwargs)["SecretString"])


def validate(value):
    # Never permit the secret to direct the rotation function to other systems/users.
    expected = {"host": os.environ["DB_HOST"], "username": os.environ["DB_USER"],
                "dbname": os.environ["DB_NAME"], "engine": "postgres"}
    if any(value.get(k) != v for k, v in expected.items()) or int(value.get("port", 5432)) != 5432:
        raise ValueError("Unexpected connection identity")
    if not isinstance(value.get("password"), str) or not value["password"]:
        raise ValueError("Missing password")


def connection(value):
    import psycopg
    validate(value)
    return psycopg.connect(host=value["host"], port=5432, dbname=value["dbname"],
                           user=value["username"], password=value["password"],
                           sslmode="verify-full", sslrootcert=os.environ["CA_BUNDLE"],
                           connect_timeout=5, autocommit=True)


def can_connect(value):
    import psycopg
    try:
        with connection(value) as conn:
            with conn.cursor() as cur:
                cur.execute("SELECT current_user")
                return cur.fetchone()[0] == value["username"]
    except psycopg.OperationalError:
        return False


def handler(event, context):
    import boto3
    from psycopg import sql
    sm = boto3.client("secretsmanager")
    arn, token, step = event["SecretId"], event["ClientRequestToken"], event["Step"]
    if arn != os.environ["SECRET_ARN"]:
        raise ValueError("Unexpected secret")
    metadata = sm.describe_secret(SecretId=arn)
    stages = metadata["VersionIdsToStages"].get(token, [])
    if not metadata.get("RotationEnabled"):
        raise ValueError("Rotation disabled")
    if "AWSCURRENT" in stages:
        return
    if "AWSPENDING" not in stages:
        raise ValueError("Invalid rotation version")
    current = secret_value(sm, arn, "AWSCURRENT")
    validate(current)
    if step == "createSecret":
        try:
            pending = secret_value(sm, arn, "AWSPENDING", token)
            validate(pending)
        except sm.exceptions.ResourceNotFoundException:
            pending = dict(current, password=sm.get_random_password(PasswordLength=48)["RandomPassword"])
            sm.put_secret_value(SecretId=arn, ClientRequestToken=token,
                                SecretString=json.dumps(pending), VersionStages=["AWSPENDING"])
        return
    pending = secret_value(sm, arn, "AWSPENDING", token)
    validate(pending)
    if step == "setSecret":
        if can_connect(pending):
            return
        with connection(current) as conn:
            with conn.cursor() as cur:
                # PostgreSQL utility statements cannot use server-bound parameters.
                # Use driver's identifier/literal escaping, never string formatting.
                # Generate the SCRAM verifier client-side; never issue a SQL
                # statement containing the clear-text password.
                verifier = conn.pgconn.encrypt_password(
                    pending["password"].encode(), current["username"].encode(), b"scram-sha-256"
                ).decode()
                cur.execute(sql.SQL("ALTER ROLE {} PASSWORD {}").format(
                    sql.Identifier(current["username"]), sql.Literal(verifier)))
    elif step == "testSecret":
        if not can_connect(pending):
            raise RuntimeError("Pending credentials failed validation")
    elif step == "finishSecret":
        if not can_connect(pending):
            raise RuntimeError("Pending credentials failed final validation")
        current_id = next((k for k, v in metadata["VersionIdsToStages"].items() if "AWSCURRENT" in v), None)
        if not current_id:
            raise RuntimeError("Missing current version")
        sm.update_secret_version_stage(SecretId=arn, VersionStage="AWSCURRENT",
                                       MoveToVersionId=token, RemoveFromVersionId=current_id)
    else:
        raise ValueError("Unsupported rotation step")
