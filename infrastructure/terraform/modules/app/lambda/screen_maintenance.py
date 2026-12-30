"""Fixed-key screen maintenance control, independent of ALB maintenance."""
import json
import os
import socket
import ssl

KEY = "ec:maintenance:enabled"


def validate(event):
    if not isinstance(event, dict) or set(event) != {"enabled"} or type(event["enabled"]) is not bool:
        raise ValueError("Expected exactly one boolean enabled field")
    return event["enabled"]


def command(stream, *args):
    values = [arg.encode("utf-8") for arg in args]
    payload = b"*" + str(len(values)).encode() + b"\r\n"
    for value in values:
        payload += b"$" + str(len(value)).encode() + b"\r\n" + value + b"\r\n"
    stream.write(payload)
    stream.flush()
    # AUTH and SET must produce an exact +OK. Never expose a Redis response.
    if stream.readline(512) != b"+OK\r\n":
        raise RuntimeError("Redis maintenance operation failed")


def handler(event, _context):
    import boto3
    enabled = validate(event)
    host = os.environ["REDIS_HOST"]
    try:
        secret = json.loads(boto3.client("secretsmanager").get_secret_value(
            SecretId=os.environ["SECRET_ARN"], VersionStage="AWSCURRENT")["SecretString"])
        if secret["username"] != "maintenance-operator" or not isinstance(secret["password"], str) or not secret["password"]:
            raise ValueError("Invalid maintenance credential")
        with socket.create_connection((host, 6379), timeout=3) as raw:
            with ssl.create_default_context().wrap_socket(raw, server_hostname=host) as tls:
                with tls.makefile("rwb") as stream:
                    command(stream, "AUTH", "maintenance-operator", secret["password"])
                    command(stream, "SET", KEY, "1" if enabled else "0")
    except Exception:
        # Do not expose the secret or raw infrastructure exception in Lambda logs.
        raise RuntimeError("Screen maintenance update failed") from None
    return {"enabled": enabled}
