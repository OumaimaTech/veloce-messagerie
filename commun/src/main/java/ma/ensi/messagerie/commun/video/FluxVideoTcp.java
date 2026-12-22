package ma.ensi.messagerie.commun.video;

import java.io.*;
import java.net.Socket;

/** TCP ne préserve pas les limites des paquets. Chaque fragment est précédé de sa longueur. */
public final class FluxVideoTcp implements AutoCloseable {
    private final Socket socket;
    private final DataInputStream entree;
    private final DataOutputStream sortie;

    public FluxVideoTcp(Socket socket) throws IOException {
        this.socket = socket;
        socket.setTcpNoDelay(true);
        entree = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        sortie = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
    }

    private static void verifier(int n) throws IOException {
        if (n <= 0 || n > ConfigurationVideo.TAILLE_MAX_PAQUET) throw new IOException("Taille vidéo invalide");
    }

    public byte[] lire() throws IOException {
        int taille = entree.readInt();
        verifier(taille);
        byte[] paquet = new byte[taille];
        entree.readFully(paquet);
        return paquet;
    }

    public synchronized void envoyer(byte[] paquet) throws IOException {
        verifier(paquet.length);
        sortie.writeInt(paquet.length);
        sortie.write(paquet);
        sortie.flush();
    }

    public int portDistant() { return socket.getPort(); }

    @Override public void close() {
        try { socket.close(); } catch (IOException ignore) { }
    }
}
