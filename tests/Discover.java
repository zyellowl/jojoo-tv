import java.net.*;
import java.nio.charset.StandardCharsets;

/** Independent control point in the emulator's network namespace (ADB does not forward multicast). */
public class Discover {
    public static void main(String[] args) throws Exception {
        String target = "urn:schemas-upnp-org:device:MediaRenderer:1";
        String message = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + target + "\r\n\r\n";
        try (MulticastSocket sock = new MulticastSocket()) {
            sock.setSoTimeout(4000);
            sock.setTimeToLive(1);
            byte[] body = message.getBytes(StandardCharsets.US_ASCII);
            sock.send(new DatagramPacket(body,body.length,InetAddress.getByName("239.255.255.250"),1900));
            DatagramPacket reply = new DatagramPacket(new byte[4096],4096);
            sock.receive(reply);
            String response = new String(reply.getData(),0,reply.getLength(),StandardCharsets.US_ASCII);
            System.out.println(response);
            if (!response.contains("ST: " + target) || !response.contains(":17889/device.xml") ||
                !response.contains("jojoo/1.0")) throw new AssertionError(response);
        }
    }
}
