data "archive_file" "synthetics" {
  for_each    = var.local_canaries
  type        = "zip"
  output_path = "${path.root}/.terraform/canary-${each.key}.zip"
  source {
    filename = "nodejs/node_modules/check.js"
    content  = <<-JS
      const https = require('node:https');
      exports.handler = async () => {
        await new Promise((resolve, reject) => {
          const req = https.get(${jsonencode(each.value.url)}, {timeout: 15000}, res => {
            if (res.statusCode !== 200) { res.resume(); reject(new Error('Unexpected status')); return; }
            let body = '';
            res.setEncoding('utf8');
            res.on('data', chunk => {
              body += chunk;
              if (body.length > 2000000) req.destroy(new Error('Response too large'));
            });
            res.on('end', () => body.includes(${jsonencode(each.value.text)}) ? resolve() : reject(new Error('Expected text missing')));
            res.on('error', reject);
          });
          req.on('timeout', () => req.destroy(new Error('Timeout')));
          req.on('error', reject);
        });
      };
    JS
  }
}
