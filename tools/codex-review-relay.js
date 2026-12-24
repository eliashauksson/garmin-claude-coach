// The only way out of the fence of tools/codex-fence.sh: a relay to OpenAI.
//
//   node codex-review-relay.js out <socket> <log>
//     Outside the fence. Listens on a unix socket, connects to the hosts below
//     and to nothing else, and logs every target as allowed or refused. The
//     name in the TLS greeting must be the host's too: OpenAI's servers share
//     their addresses with other sites, which another name would reach.
//   node codex-review-relay.js in <socket> <port> <command...>
//     Inside. Listens on 127.0.0.1:<port>, passes connections to the socket,
//     runs the command and exits with its status.
//
// Tests: tools/codex-review-test.sh and tools/codex-write-test.sh
"use strict";
const fs = require("fs");
const http = require("http");
const net = require("net");
const os = require("os");
const { spawn } = require("child_process");

const allowed = new Set(["chatgpt.com:443", "api.openai.com:443", "auth.openai.com:443"]);
const maxRecord = 16384; // bytes in a TLS record, without its header
const greetingTimeout = 10000; // ms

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

// Read the parts of a TLS message; throws when it ends too early.
function reader(buffer) {
  let at = 0;
  const take = (count) => {
    if (at + count > buffer.length) throw new Error("broken TLS greeting");
    at += count;
    return buffer.subarray(at - count, at);
  };
  const number = (size) => take(size).readUIntBE(0, size);
  const block = (size) => take(number(size)); // its length comes first, in size bytes
  return { take, number, block, atEnd: () => at === buffer.length };
}

// The server name in a TLS record with a ClientHello (RFC 8446, 4.1.2 and
// RFC 6066, 3). Throws unless there is exactly one, in plain text.
function serverName(record) {
  const message = reader(record.subarray(5));
  if (message.number(1) !== 1) throw new Error("no TLS greeting");
  const hello = reader(message.block(3));
  hello.take(2 + 32); // version, random
  hello.block(1); // session
  hello.block(2); // ciphers
  hello.block(1); // compression
  const extensions = reader(hello.block(2));
  const names = [];
  while (!extensions.atEnd()) {
    const type = extensions.number(2);
    const data = extensions.block(2);
    if (type === 0xfe0d) throw new Error("encrypted TLS name"); // the plain name can be a pretext
    if (type === 0) names.push(data);
  }
  if (names.length !== 1) throw new Error(names.length ? "several TLS names" : "no TLS name");
  const list = reader(names[0]);
  const entry = reader(list.block(2));
  const type = entry.number(1);
  const name = entry.block(2).toString("latin1");
  if (type !== 0 || ![message, hello, list, entry].every((part) => part.atEnd())) throw new Error("broken TLS greeting");
  return name;
}

// Read the client's first TLS record, then call done(problem, everything read).
function readGreeting(client, host, head, done) {
  let got = Buffer.alloc(0);
  const finish = (problem) => {
    clearTimeout(timer);
    client.off("data", add).off("end", ended).off("close", ended);
    client.pause();
    done(problem, got);
  };
  const ended = () => finish("closed before the TLS greeting");
  const add = (data) => {
    got = Buffer.concat([got, data]);
    if (got.length > 0 && got[0] !== 22) return finish("not TLS");
    if (got.length < 5) return;
    const size = got.readUInt16BE(3);
    if (size > maxRecord) return finish("TLS greeting too long");
    if (got.length < 5 + size) return;
    let problem;
    try {
      const name = serverName(got.subarray(0, 5 + size));
      if (name !== host) problem = `TLS name ${JSON.stringify(name)}`;
    } catch (error) {
      problem = error.message;
    }
    finish(problem);
  };
  const timer = setTimeout(() => finish("no TLS greeting in time"), greetingTimeout);
  client.on("data", add).on("end", ended).on("close", ended);
  add(head);
}

function outside(socketPath, logPath) {
  const log = (verdict, target) => fs.appendFileSync(logPath, `${verdict} ${target}\n`);

  const server = http.createServer((request, response) => {
    log("refused", `${request.method} ${request.url}`);
    response.writeHead(403, { Connection: "close", "Content-Length": 0 }).end();
  });
  server.on("connect", (request, client, head) => {
    const target = request.url;
    client.on("error", () => client.destroy());
    if (!allowed.has(target)) {
      log("refused", target);
      client.end("HTTP/1.1 403 Forbidden\r\n\r\n");
      return;
    }
    client.write("HTTP/1.1 200 Connection Established\r\n\r\n");
    const [host, port] = target.split(":");
    readGreeting(client, host, head, (problem, greeting) => {
      if (problem) {
        log("refused", `${target}: ${problem}`);
        client.destroy();
        return;
      }
      log("allowed", target);
      const upstream = net.connect({ host, port: Number(port), allowHalfOpen: true });
      upstream.on("error", (error) => {
        if (error.syscall !== "read" && error.syscall !== "write") log("failed", `${target} ${error.code}`);
      });
      upstream.write(greeting);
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
