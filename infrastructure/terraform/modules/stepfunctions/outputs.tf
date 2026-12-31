output "aws_sfn_state_machine_jobnet" {
  value = { for k, v in aws_sfn_state_machine.jobnet : k => { arn = v.arn } }
}
