import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

/** Test AVD only. Forward synthetic sender packets to jojoo on the same emulator. */
public final class AudioProbe {
    public static void main(String[] args) throws Exception {
        try (DatagramSocket control = new DatagramSocket();
             DatagramSocket data = new DatagramSocket();
             DataInputStream input = new DataInputStream(new BufferedInputStream(System.in))) {
            byte[] bytes = new byte[4096];
            InetAddress receiver = InetAddress.getByName("127.0.0.1");
            while (true) {
                int port = input.readUnsignedShort();
                if (port != 17103 && port != 17104) return;
                int length = input.readUnsignedShort();
                if (length > bytes.length) return;
                input.readFully(bytes, 0, length);
                DatagramPacket packet = new DatagramPacket(bytes, length, receiver, port);
                (port == 17103 ? control : data).send(packet);
            }
        }
    }
}
