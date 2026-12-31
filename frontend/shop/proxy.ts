import { NextRequest, NextResponse } from "next/server";
import { admit, COOKIE_OPTIONS, isExcluded, isVisitId, newVisitId, VISIT_COOKIE, VISIT_HEADER } from "./src/admission/gate.ts";
import { admissionStore, isScreenMaintenanceEnabled } from "./src/admission/redis-store.ts";
import { createNotice } from "./src/admission/notice.ts";

export async function proxy(request: NextRequest) {
  const headers = new Headers(request.headers);
  // Discard browser-supplied values even on excluded paths.
  headers.delete(VISIT_HEADER);
  if (isExcluded(request.nextUrl.pathname)) {
    return NextResponse.next({ request: { headers } });
  }

  if (await isScreenMaintenanceEnabled()) {
    const notice = createNotice(request.method, request.headers.get("accept"), true);
    return new NextResponse(notice.body, { status: notice.status, headers: notice.headers });
  }

  const visits = request.cookies.getAll(VISIT_COOKIE);
  const existing = visits.length === 1 && isVisitId(visits[0].value) ? visits[0].value : undefined;
  const visitId = existing ?? newVisitId();
  headers.set(VISIT_HEADER, visitId);
  const allowed = await admit(admissionStore, visitId);
  let response: NextResponse;
  if (allowed) {
    response = NextResponse.next({ request: { headers } });
    // Admission decisions should never be reused by CDN or browser caches.
    response.headers.set("Cache-Control", "private, no-store");
  } else {
    const notice = createNotice(request.method, request.headers.get("accept"));
    response = new NextResponse(notice.body, { status: notice.status, headers: notice.headers });
  }
  if (!existing) response.cookies.set(VISIT_COOKIE, visitId, COOKIE_OPTIONS);
  return response;
}
