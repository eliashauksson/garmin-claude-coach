import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.*;

/** Stands in for BRouter in coach.routing-test: notes its start and every request, and answers by the first longitude. */
public class BRouter {
    public static void main(String[] args) throws Exception {
        Path log = Path.of(args[0]);
        note(log, "start");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(args[1])), 0);
        server.createContext("/brouter", x -> {
            String q = x.getRequestURI().getRawQuery();
            note(log, q);
            String first = q.replaceAll(".*lonlats=([^,]*),.*", "$1");
            String last = q.replaceAll(".*,", "");
            boolean ok = !first.startsWith("8") && !(first.startsWith("9") && last.equals("46.100000"));
            byte[] body = (ok ? "{\"features\": []}"
                : first.startsWith("8.1") ? "from-position not mapped in existing datafile\n"
                : first.startsWith("8.2") ? "pass0 timeout after 25 seconds\n"
                : "no track found at pass=0\n").getBytes();
            if (first.startsWith("8.9")) Runtime.getRuntime().halt(1);
            x.sendResponseHeaders(ok ? 200 : 400, body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        server.start();
    }

    static synchronized void note(Path log, String s) throws java.io.IOException {
        Files.writeString(log, s + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
