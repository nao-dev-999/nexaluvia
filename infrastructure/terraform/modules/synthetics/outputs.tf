output "aws_synthetics_canary_main" {
  value = { for k, v in aws_synthetics_canary.main : k => { name = v.name } }
}

output "aws_synthetics_canary_singapore" {
  value = { for k, v in aws_synthetics_canary.singapore : k => { name = v.name } }
}
