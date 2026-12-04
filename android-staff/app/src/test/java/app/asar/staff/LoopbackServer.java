package app.asar.staff;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Tiny, loopback-only HTTP fixture; Android's Java compilation does not expose jdk.httpserver. */
final class LoopbackServer implements AutoCloseable {
  interface Handler {
    Reply reply(String path, Map<String, String> headers, byte[] body) throws Exception;
  }

  static final class Reply {
    final int status;
    final String body, location;

    Reply(int status, String body) {
      this(status, body, "");
    }

    Reply(int status, String body, String location) {
      this.status = status;
      this.body = body;
      this.location = location;
    }
  }

  final ServerSocket server;
  final Thread thread;
  volatile Throwable failure;

  LoopbackServer(Handler handler) throws Exception {
    server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
    thread =
        new Thread(
            () -> {
              while (!server.isClosed())
                try (Socket client = server.accept()) {
                  client.setSoTimeout(5000);
                  InputStream in = client.getInputStream();
                  String request = line(in);
                  Map<String, String> headers = new LinkedHashMap<>();
                  String value;
                  while (!(value = line(in)).isEmpty()) {
                    int colon = value.indexOf(':');
                    if (colon > 0)
                      headers.put(
                          value.substring(0, colon).toLowerCase(Locale.ROOT),
                          value.substring(colon + 1).trim());
                  }
                  int length = Integer.parseInt(headers.getOrDefault("content-length", "0"));
                  if (length > 1024 * 1024) throw new IOException("Fixture request too large");
                  byte[] body = new byte[length];
                  int offset = 0;
                  while (offset < length) {
                    int count = in.read(body, offset, length - offset);
                    if (count < 0) throw new EOFException();
                    offset += count;
                  }
                  Reply reply = handler.reply(request.split(" ")[1], headers, body);
                  byte[] response = reply.body.getBytes(StandardCharsets.UTF_8);
                  OutputStream out = client.getOutputStream();
                  out.write(
                      ("HTTP/1.1 "
                              + reply.status
                              + " Fixture\r\nContent-Type: application/json\r\nContent-Length: "
                              + response.length
                              + "\r\nConnection: close\r\n"
                              + (reply.location.isEmpty()
                                  ? ""
                                  : "Location: " + reply.location + "\r\n")
                              + "\r\n")
                          .getBytes(StandardCharsets.UTF_8));
                  out.write(response);
                  out.flush();
                } catch (Exception e) {
                  if (!server.isClosed()) failure = e;
                }
            },
            "staff-http-fixture");
    thread.setDaemon(true);
    thread.start();
  }

  static String line(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    for (int b; (b = in.read()) != -1; ) {
      if (b == '\n') return out.toString("UTF-8").replace("\r", "");
      out.write(b);
      if (out.size() > 8192) throw new IOException("Fixture header too long");
    }
    throw new EOFException();
  }

  String origin() {
    return "http://127.0.0.1:" + server.getLocalPort();
  }

  @Override
  public void close() throws Exception {
    server.close();
    thread.join(1000);
    if (failure != null) throw new AssertionError(failure);
  }
}
