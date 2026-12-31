locals {
  prefix_access = {
    admin = [{ bucket = "images", prefixes = ["products/", "features/"], actions = ["s3:PutObject", "s3:AbortMultipartUpload"] }]
    api   = [{ bucket = "files", prefixes = ["import/products/", "import/prices/"], actions = ["s3:GetObject", "s3:PutObject", "s3:AbortMultipartUpload"] }]
    batch = [
      { bucket = "files", prefixes = ["inbound/", "work/", "outbound/", "report/", "import/products/", "import/prices/"], actions = ["s3:GetObject", "s3:PutObject", "s3:AbortMultipartUpload"] },
      { bucket = "oplogs", prefixes = ["operation/"], actions = ["s3:GetObject", "s3:PutObject", "s3:AbortMultipartUpload"] },
      { bucket = "logs", prefixes = ["www/", "admin/", "api/", "batch/", "aurora/", "vpcflow/", "cloudfront/"], actions = ["s3:GetObject", "s3:PutObject", "s3:AbortMultipartUpload"] }
    ]
  }
}
