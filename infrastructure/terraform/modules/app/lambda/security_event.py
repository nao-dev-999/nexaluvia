"""Notify security events without personal information or raw event payload."""
import json
import os
from urllib.parse import quote

def handler(event, context):
    import boto3
    kind = event.get("detail-type", "")
    detail = event.get("detail", {})
    if kind == "GuardDuty Malware Protection Object Scan Result":
        obj = detail.get("s3ObjectDetails", {})
        if obj.get("bucketName") not in json.loads(os.environ["BUCKETS"]):
            return
        status = detail.get("scanResultDetails", {}).get("scanResultStatus", "UNKNOWN")
        if status == "NO_THREATS_FOUND":
            return
        if obj.get("bucketName") == os.environ["IMAGES"] and status == "THREATS_FOUND":
            key = obj.get("objectKey", "")
            if key.startswith("products/"):
                # No raw wildcard from an object key. Use stable caller reference for retries.
                path = "/" + quote(key, safe="/-_.~")
                boto3.client("cloudfront").create_invalidation(
                    DistributionId=os.environ["DIST"],
                    InvalidationBatch={"Paths": {"Quantity": 1, "Items": [path]},
                                       "CallerReference": event["id"]})
    boto3.client("sns").publish(TopicArn=os.environ["TOPIC"], Subject="Nexaluvia security event",
                                Message=json.dumps({"eventType": kind, "eventId": event.get("id"),
                                                    "region": event.get("region"), "time": event.get("time")}))
