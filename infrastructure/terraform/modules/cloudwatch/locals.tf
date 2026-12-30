locals {
  external_patterns = {
    AuthorizationAttemptCount  = "{ $.event = \"end\" && $.system = \"IF0001\" && $.operation = \"与信\" }"
    AuthorizationFailureCount  = "{ $.event = \"end\" && $.system = \"IF0001\" && $.operation = \"与信\" && ($.result = \"failure\" || $.result = \"timeout\") }"
    PaymentApiErrorCount       = "{ $.event = \"end\" && $.system = \"IF0001\" && ($.level = \"WARN\" || $.level = \"ERROR\") }"
    OtherExternalApiErrorCount = "{ $.event = \"end\" && $.system != \"IF0001\" && ($.level = \"WARN\" || $.level = \"ERROR\") }"
    ExternalApiTimeoutCount    = "{ $.event = \"end\" && $.result = \"timeout\" }"
  }
}
