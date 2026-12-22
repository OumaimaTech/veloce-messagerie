package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.ConfigurationAudio;
import ma.ensi.messagerie.commun.service.CaptureAudio;
import ma.ensi.messagerie.commun.service.LectureAudio;
import ma.ensi.messagerie.serveur.reseau.ServiceSms;
import ma.ensi.messagerie.serveur.reseau.SmsException;

import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

final class SupportAudioTest {

    private SupportAudioTest() {
    }

    record EnvoiSms(String numero, String code) {
    }

    static final class ServiceSmsCapture implements ServiceSms {

        final BlockingQueue<EnvoiSms> envois = new LinkedBlockingQueue<>();
        final Map<String, String> derniersCodes = new ConcurrentHashMap<>();
        final AtomicBoolean echec = new AtomicBoolean(false);
        final AtomicLong compteur = new AtomicLong();

        @Override
        public void envoyerCode(String numeroTelephone, String code) throws SmsException {
            if (echec.get()) {
                throw new SmsException("Fournisseur SMS indisponible");
            }
            compteur.incrementAndGet();
            derniersCodes.put(numeroTelephone, code);
            envois.offer(new EnvoiSms(numeroTelephone, code));
        }

        String attendreCode(String numeroTelephone, long delaiMs) throws InterruptedException {
            long echeance = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delaiMs);
            while (System.nanoTime() < echeance) {
                String code = derniersCodes.get(numeroTelephone);
                if (code != null) {
                    return code;
                }
                Thread.sleep(10L);
            }
            throw new AssertionError("Aucun code SMS recu pour " + numeroTelephone);
        }
    }

    static final class CaptureAudioFactice implements CaptureAudio {

        private final byte[] bloc;
        private final long delaiMs;
        private final AtomicLong blocsLus = new AtomicLong();
        private volatile boolean ferme;

        CaptureAudioFactice(int motif) {
            this(motif, 20L);
        }

        CaptureAudioFactice(int motif, long delaiMs) {
            this.bloc = new byte[ConfigurationAudio.OCTETS_PAR_BLOC];
            Arrays.fill(this.bloc, (byte) motif);
            this.delaiMs = delaiMs;
        }

        @Override
        public int lire(byte[] tampon, int offset, int longueur) throws IOException {
            if (ferme) {
                throw new IOException("Source audio fermee");
            }
            int nombre = Math.min(longueur, bloc.length);
            System.arraycopy(bloc, 0, tampon, offset, nombre);
            blocsLus.incrementAndGet();
            if (delaiMs > 0L) {
                try {
                    Thread.sleep(delaiMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Lecture audio interrompue", e);
                }
            }
            return nombre;
        }

        long blocsLus() {
            return blocsLus.get();
        }

        @Override
        public void close() {
            ferme = true;
        }
    }

    static final class LectureAudioCapture implements LectureAudio {

        final BlockingQueue<byte[]> blocs = new LinkedBlockingQueue<>();
        private volatile boolean ferme;

        @Override
        public void ecrire(byte[] donnees, int offset, int longueur) {
            if (!ferme) {
                blocs.offer(Arrays.copyOfRange(donnees, offset, offset + longueur));
            }
        }

        @Override
        public void close() {
            ferme = true;
        }

        boolean attendreBloc(byte motif, long delaiMs) throws InterruptedException {
            long echeance = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delaiMs);
            while (System.nanoTime() < echeance) {
                long restant = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(echeance - System.nanoTime()));
                byte[] bloc = blocs.poll(Math.min(restant, 100L), TimeUnit.MILLISECONDS);
                if (bloc != null && bloc.length == ConfigurationAudio.OCTETS_PAR_BLOC && uniforme(bloc, motif)) {
                    return true;
                }
            }
            return false;
        }

        boolean aucunBloc(byte motif, long delaiMs) throws InterruptedException {
            long echeance = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delaiMs);
            while (System.nanoTime() < echeance) {
                long restant = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(echeance - System.nanoTime()));
                byte[] bloc = blocs.poll(Math.min(restant, 50L), TimeUnit.MILLISECONDS);
                if (bloc != null && uniforme(bloc, motif)) {
                    return false;
                }
            }
            return true;
        }

        void vider() {
            blocs.clear();
        }

        private static boolean uniforme(byte[] bloc, byte motif) {
            for (byte valeur : bloc) {
                if (valeur != motif) {
                    return false;
                }
            }
            return true;
        }
    }

    static void envoyerPaquets(int port, byte[]... paquets) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            try (DataOutputStream sortie = new DataOutputStream(socket.getOutputStream())) {
                for (byte[] paquet : paquets) {
                    sortie.writeInt(paquet.length);
                    sortie.write(paquet);
                }
            }
        }
    }

    static FabriqueAudio fabrique(CaptureAudio source, LectureAudio sortie) {
        return (appelId, utilisateur, destinataire, hote, portAudio, jeton) ->
                new ClientAudioReseau(appelId, utilisateur, destinataire, hote, portAudio, jeton, source, sortie);
    }
}
