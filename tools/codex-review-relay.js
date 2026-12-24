// The only way out of the fence of tools/codex-review.sh: a relay to OpenAI.
//
//   node codex-review-relay.js out <socket> <log>
//     Outside the fence. Listens on a unix socket, connects to the hosts below
//     and to nothing else, and logs every target as allowed or refused.
//   node codex-review-relay.js in <socket> <port> <command...>
//     Inside. Listens on 127.0.0.1:<port>, passes connections to the socket,
//     runs the command and exits with its status.
//
// Tests: tools/codex-review-test.sh
"use strict";
const fs = require("fs");
const http = require("http");
const net = require("net");
const os = require("os");
const { spawn } = require("child_process");

const allowed = new Set(["chatgpt.com:443", "api.openai.com:443", "auth.openai.com:443"]);

function fail(message, status = 1) {
  console.error(`codex-review-relay: ${message}`);
  process.exit(status);
}

// Pass data both ways; when one side is gone, so is the other.
function join(a, b) {
  a.pipe(b);
  b.pipe(a);
  a.on("close", () => b.destroy());
  b.on("close", () => a.destroy());
}

function outside(socketPath, logPath) {
  const log = (verdict, target) => fs.appendFileSync(logPath, `${verdict} ${target}\n`);

  const server = http.createServer((request, response) => {
    log("refused", `${request.method} ${request.url}`);
    response.writeHead(403, { Connection: "close" }).end();
  });
  server.on("connect", (request, client, head) => {
    const target = request.url;
    client.on("error", () => client.destroy());
    if (!allowed.has(target)) {
      log("refused", target);
      client.end("HTTP/1.1 403 Forbidden\r\n\r\n");
      return;
    }
    log("allowed", target);
    const [host, port] = target.split(":");
    const upstream = net.connect({ host, port: Number(port), allowHalfOpen: true });
    const failed = (error) => {
      log("failed", `${target} ${error.code}`);
      client.end("HTTP/1.1 502 Bad Gateway\r\n\r\n");
    };
    upstream.once("error", failed);
    upstream.once("connect", () => {
      upstream.off("error", failed);
      upstream.on("error", () => upstream.destroy());
      client.write("HTTP/1.1 200 Connection Established\r\n\r\n");
      upstream.write(head);
      join(client, upstream);
    });
  });
  server.on("error", (error) => fail(error.message));
  server.listen(socketPath);
}

function inside(socketPath, port, [command, ...args]) {
  const server = net.createServer({ allowHalfOpen: true }, (client) => {
    const relay = net.connect({ path: socketPath, allowHalfOpen: true });
    client.on("error", () => client.destroy());
    relay.on("error", (error) => {
      // Without the relay outside the command can only wait: end it now.
      if (error.syscall === "connect") fail(`the relay outside the fence is gone (${error.code})`);
      relay.destroy();
    });
    join(client, relay);
  });
  server.on("error", (error) => fail(error.message));
  server.listen(Number(port), "127.0.0.1", () => {
    const child = spawn(command, args, { stdio: "inherit" });
    child.on("error", (error) => fail(error.message, 127));
    child.on("exit", (status, signal) => process.exit(status ?? 128 + os.constants.signals[signal]));
  });
}

const [role, socketPath, third, ...command] = process.argv.slice(2);
if (role === "out" && third && command.length === 0) outside(socketPath, third);
else if (role === "in" && command.length > 0) inside(socketPath, third, command);
else fail("usage: out <socket> <log> | in <socket> <port> <command...>", 2);
