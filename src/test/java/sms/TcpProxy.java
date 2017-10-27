package sms;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A loopback relay that stands in for a database that goes away: it can cut every connection, or stall,
 * taking what is sent and never answering, as a hung server or a silent network does.
 */
final class TcpProxy implements AutoCloseable {
    private final ServerSocket server;
    private final int targetPort;
    private final List<Socket> open = new CopyOnWriteArrayList<>();
    private volatile boolean down;
    private volatile boolean stalled;

    TcpProxy(int targetPort) throws IOException {
        this.targetPort = targetPort;
        this.server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(this::accept);
    }

    int port() {
        return server.getLocalPort();
    }

    void down() throws IOException {
        down = true;
        for (Socket socket : open) {
            socket.close();
        }
        open.clear();
    }

    /** Until {@link #up}, new and open connections accept bytes and nothing comes out the other side. */
    void stall() {
        stalled = true;
    }

    /** Ends an outage or a stall. Bytes swallowed while stalled stay lost. */
    void up() {
        down = false;
        stalled = false;
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                Socket client = server.accept();
                if (down) {
                    client.close();
                    continue;
                }
                Socket target = new Socket(InetAddress.getLoopbackAddress(), targetPort);
                open.add(client);
                open.add(target);
                Thread.ofVirtual().start(() -> relay(client, target));
                Thread.ofVirtual().start(() -> relay(target, client));
            } catch (IOException e) {
                // Closing the server ends the loop; any other failure shows up in the test as no connection.
            }
        }
    }

    private void relay(Socket from, Socket to) {
        try (from; to; InputStream in = from.getInputStream(); OutputStream out = to.getOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                if (!stalled) {
                    out.write(buffer, 0, read);
                    out.flush();
                }
            }
        } catch (IOException e) {
            // Either side closed, which is how a relay ends.
        }
    }

    @Override
    public void close() throws IOException {
        server.close();
        down();
    }
}
