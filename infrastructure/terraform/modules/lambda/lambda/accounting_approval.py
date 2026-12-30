"""Two independent IAM-authenticated approvals for manual BT0016."""
import hashlib
import json
import os
import time

def result(status, message):
    return {"statusCode": status, "headers": {"content-type": "application/json"},
            "body": json.dumps({"message": message})}


def identity(event):
    """Trust API Gateway IAM identity, never a request body identity."""
    iam = event.get("requestContext", {}).get("authorizer", {}).get("iam", {})
    arn = iam.get("userArn", "")
    parts = arn.split("/")
    # Only IAM Identity Center assumed-role sessions; administrators must assign
    # separate groups and prevent arbitrary session names/role assumption.
    if len(parts) != 3 or ":assumed-role" not in parts[0] or not parts[1].startswith("AWSReservedSSO_"):
        raise ValueError("Identity Center session required")
    return parts[2].casefold()


def create_request(event, table, sns, now):
    # Only the workflow role may invoke this function directly.
    execution = event["execution"]
    request = hashlib.sha256((execution + ":" + str(event["entered"])).encode()).hexdigest()[:32]
    table.put_item(Item={"id": request, "state": "PENDING", "token": event["token"],
                         "execution": execution, "expires": now + 14400},
                   ConditionExpression="attribute_not_exists(id)")
    sns.publish(TopicArn=os.environ["TOPIC"],
                Subject="BT0016 manual approval required",
                Message="Accounting confirmation and independent approval required. Request: " + request)
    return {"request": request}


def confirm(event, table, key, user, now):
    # Caller explicitly confirms accounting has not imported the record.
    try:
        body = json.loads(event.get("body") or "{}")
    except (ValueError, TypeError):
        return result(400, "Invalid request")
    if not isinstance(body, dict) or body.get("notImported") is not True:
        return result(400, "Accounting must confirm not imported")
    table.update_item(Key={"id": key}, UpdateExpression="SET #s=:next, confirmedBy=:user",
                      ConditionExpression="#s=:old AND expires>:now",
                      ExpressionAttributeNames={"#s": "state"},
                      ExpressionAttributeValues={":next": "CONFIRMED", ":old": "PENDING", ":user": user, ":now": now})
    return result(200, "Confirmed; independent approval required")


def finish_callback(table, sf, key, token):
    from botocore.exceptions import ClientError

    try:
        sf.send_task_success(taskToken=token, output=json.dumps({"id": "BT0016", "approved": True}))
    except ClientError as exc:
        if exc.response["Error"]["Code"] not in ("TaskDoesNotExist", "TaskTimedOut", "InvalidToken"):
            # Fail closed: the response may have been lost after acceptance.
            raise
        table.update_item(Key={"id": key}, UpdateExpression="SET #s=:expired REMOVE #t",
                          ExpressionAttributeNames={"#s": "state", "#t": "token"},
                          ExpressionAttributeValues={":expired": "EXPIRED"})
        return result(409, "Workflow no longer waiting")
    table.update_item(Key={"id": key}, UpdateExpression="SET #s=:done REMOVE #t",
                      ExpressionAttributeNames={"#s": "state", "#t": "token"},
                      ExpressionAttributeValues={":done": "APPROVED"})
    return result(200, "Approved")


def approve(table, sf, key, item, user, now):
    if item.get("confirmedBy") == user:
        return result(403, "Confirmation and approval must be different users")
    table.update_item(Key={"id": key}, UpdateExpression="SET #s=:next, approvedBy=:user",
                      ConditionExpression="#s=:old AND expires>:now AND confirmedBy<>:user",
                      ExpressionAttributeNames={"#s": "state"},
                      ExpressionAttributeValues={":next": "APPROVING", ":old": "CONFIRMED", ":user": user, ":now": now})
    return finish_callback(table, sf, key, item["token"])


def handle_api(event, table, sf, now):
    try:
        user = identity(event)
    except ValueError:
        return result(403, "Identity Center session required")
    path = event.get("pathParameters") or {}
    key = path.get("id", "")
    if len(key) != 32 or any(x not in "0123456789abcdef" for x in key):
        return result(400, "Invalid request")
    route = event.get("routeKey")
    item = table.get_item(Key={"id": key}, ConsistentRead=True).get("Item")
    if not item or item["expires"] <= now:
        return result(404, "Request missing or expired")
    try:
        if route == "POST /approvals/{id}/confirm":
            return confirm(event, table, key, user, now)
        if route == "POST /approvals/{id}/approve":
            return approve(table, sf, key, item, user, now)
    except table.meta.client.exceptions.ConditionalCheckFailedException:
        return result(409, "Invalid approval state")
    return result(404, "Invalid route")


def handler(event, context):
    import boto3

    table = boto3.resource("dynamodb").Table(os.environ["TABLE"])
    now = int(time.time())
    if "requestContext" not in event:
        return create_request(event, table, boto3.client("sns"), now)
    return handle_api(event, table, boto3.client("stepfunctions"), now)
