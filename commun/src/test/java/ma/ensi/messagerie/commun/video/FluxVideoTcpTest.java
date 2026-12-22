package ma.ensi.messagerie.commun.video;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.net.*;
import static org.junit.jupiter.api.Assertions.*;

class FluxVideoTcpTest {
    @Test void paquetsFragmentesEtConsecutifs() throws Exception {
        try (var srv = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
             var client = new Socket(srv.getInetAddress(), srv.getLocalPort());
             var pair = srv.accept();
             var flux = new FluxVideoTcp(pair)) {
            pair.setSoTimeout(2000);
            var sortie = new DataOutputStream(client.getOutputStream());
            sortie.writeInt(3);
            sortie.write(1);
            sortie.flush();
            sortie.write(new byte[]{2,3,0,0,0,1,4});
            assertArrayEquals(new byte[]{1,2,3}, flux.lire());
            assertArrayEquals(new byte[]{4}, flux.lire());
            sortie.writeInt(Integer.MAX_VALUE);
            assertThrows(IOException.class, flux::lire);
            sortie.writeInt(10);
            sortie.write(1);
            client.shutdownOutput();
            assertThrows(EOFException.class, flux::lire);
        }
    }
}
