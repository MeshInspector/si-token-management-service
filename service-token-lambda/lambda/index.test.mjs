import assert from "node:assert/strict";
import http from "node:http";
import { after, before, test } from "node:test";
import { issueToken } from "./index.mjs";

const SECRET = "test-secret";
const REQUEST = { accountUid: "account-1", userUid: "user-1", permissions: [], ttlSeconds: 300 };

let base;
let sent;
const server = http.createServer((request, response) => {
  const chunks = [];
  request.on("data", (chunk) => chunks.push(chunk));
  request.on("end", () => {
    if (request.url !== "/v1/tokens/service" || request.headers.authorization !== SECRET) {
      response.writeHead(401).end("Invalid or missing credentials");
      return;
    }
    sent = JSON.parse(Buffer.concat(chunks).toString());
    response.writeHead(201, { "Content-Type": "application/json" }).end(JSON.stringify({ token: "pt-1", expireAt: 42 }));
  });
});

before(async () => {
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  base = `http://127.0.0.1:${server.address().port}`;
});
after(() => server.close());

test("returns the token the token service issued for the request", async () => {
  assert.deepEqual(await issueToken(REQUEST, SECRET, base), { token: "pt-1", expireAt: 42 });
  assert.deepEqual(sent, REQUEST);
});

test("never passes root_admin to the token service", async () => {
  await issueToken({ ...REQUEST, permissions: ["cases_read", "root_admin"] }, SECRET, base);
  assert.deepEqual(sent.permissions, ["cases_read"]);
});

test("fails when the token service refuses", async () => {
  await assert.rejects(issueToken(REQUEST, "wrong-secret", base), /Token service answered 401/);
});
