import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/** Query DNS-SD with a legacy unicast reply and check for the AirPlay instance. */
public class FindMirror {
    public static void main(String[] args) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream dns = new DataOutputStream(bytes);
        dns.writeShort(42);
        dns.writeShort(0);
        dns.writeShort(1);
        dns.write(new byte[6]);
        for (String label: new String[]{"_airplay", "_tcp", "local"}) {
            dns.writeByte(label.length());
            dns.writeBytes(label);
        }
        dns.writeByte(0);
        dns.writeShort(12);
        dns.writeShort(1);
        byte[] packet = bytes.toByteArray();
        try (MulticastSocket sock = new MulticastSocket()) {
            sock.setSoTimeout(1200);
            sock.setTimeToLive(255);
            for (int n = 0; n < 5; n++) {
                sock.send(new DatagramPacket(packet, packet.length, InetAddress.getByName("224.0.0.251"), 5353));
                DatagramPacket response = new DatagramPacket(new byte[8192], 8192);
                try { sock.receive(response); } catch (SocketTimeoutException e) { continue; }
                String data = new String(response.getData(), 0, response.getLength(), StandardCharsets.ISO_8859_1);
                if (data.contains("_airplay") && data.contains("jojoo")) {
                    System.out.println("Found jojoo._airplay._tcp.local at " + response.getAddress().getHostAddress());
                    return;
                }
            }
        }
        throw new AssertionError("No jojoo DNS-SD reply");
    }
}
