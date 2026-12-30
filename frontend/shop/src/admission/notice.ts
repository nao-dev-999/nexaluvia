import { RETRY_SECONDS } from "./gate.ts";

const html = `<!doctype html>
<html lang="ja"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex,nofollow">
<meta http-equiv="refresh" content="${RETRY_SECONDS}">
<title>ただいま混雑しています | Nexaluvia</title>
<style>
body{font-family:system-ui,sans-serif;margin:0;background:#f6f7f8;color:#20242b;display:grid;min-height:100vh;place-items:center}
main{box-sizing:border-box;max-width:36rem;width:calc(100% - 2rem);padding:2.5rem;background:#fff;border:1px solid #dfe3e8;border-radius:12px}
h1{font-size:1.5rem;margin:0 0 1rem}p{line-height:1.8;margin:0 0 .75rem}p:last-child{margin:0;color:#525b65}
</style></head><body><main>
<h1>ただいま混雑しています</h1>
<p>アクセスが集中しています。しばらくお待ちください。</p>
<p>30秒ごとに空き状況を確認し、入場できるようになりましたら自動的に元の画面を表示します。</p>
</main></body></html>`;

/** Only GET document navigations are automatically retried; never replay a mutation. */
export function createNotice(method: string, accept: string | null, maintenance = false): Response {
  const message = maintenance ? "ただいまメンテナンス中です" : "ただいま混雑しています";
  const document = method === "GET" && (accept ?? "").includes("text/html");
  let body: string | null;
  if (method === "HEAD") {
    body = null;
  } else if (document) {
    body = maintenance ? html.replaceAll("ただいま混雑しています", message)
      .replace("アクセスが集中しています。しばらくお待ちください。", "サービスのメンテナンスを実施しています。しばらくお待ちください。")
      .replace("30秒ごとに空き状況を確認し、入場できるようになりましたら自動的に元の画面を表示します。", "30秒ごとに状況を確認します。")
      : html;
  } else {
    body = JSON.stringify({ message, retryAfterSeconds: RETRY_SECONDS });
  }
  return new Response(body, {
    status: 503,
    headers: {
      "Content-Type": document ? "text/html; charset=utf-8" : "application/json; charset=utf-8",
      "Retry-After": String(RETRY_SECONDS),
      "Cache-Control": "private, no-store, max-age=0",
      "X-Robots-Tag": "noindex, nofollow",
      "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'",
    },
  });
}
