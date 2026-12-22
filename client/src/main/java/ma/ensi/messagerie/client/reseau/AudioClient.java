package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.media.SortieAudio;
import ma.ensi.messagerie.commun.media.SourceAudio;
import ma.ensi.messagerie.commun.protocole.CodecPaquetAudio;
import ma.ensi.messagerie.commun.protocole.ConfigurationAudio;
import ma.ensi.messagerie.commun.protocole.PaquetAudio;
import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import ma.ensi.messagerie.commun.service.SessionAudio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class AudioClient implements SessionAudio {

    private static final Logger LOG = LoggerFactory.getLogger(AudioClient.class);

    private final String appelId;
    private final String utilisateur;
    private final String destinataire;
    private final String hote;
    private final int portAudio;
    private final String jeton;
    private final SourceAudio source;
    private final SortieAudio sortie;
    private final AtomicBoolean actif = new AtomicBoolean(false);
    private final AtomicBoolean microCoupe = new AtomicBoolean(false);
    private final AtomicBoolean ressourcesFermees = new AtomicBoolean(false);
    private final AtomicLong sequence = new AtomicLong();
    private final AtomicLong paquetsEnvoyes = new AtomicLong();
    private final AtomicLong paquetsRecus = new AtomicLong();

    private volatile DatagramSocket socket;
    private volatile InetSocketAddress cible;
    private volatile Thread threadEmission;
    private volatile Thread threadReception;

    public AudioClient(String appelId, String utilisateur, String destinataire, String hote, int portAudio,
                       String jeton, SourceAudio source, SortieAudio sortie) {
        ValidateurProtocole.validerIdentifiantAppel(appelId);
        String utilisateurNormalise = ValidateurProtocole.normaliserNomUtilisateur(utilisateur);
        ValidateurProtocole.validerNomUtilisateur(utilisateurNormalise);
        String destinataireNormalise = ValidateurProtocole.normaliserNomUtilisateur(destinataire);
        ValidateurProtocole.validerNomUtilisateur(destinataireNormalise);
        ValidateurProtocole.validerAdresse(hote);
        ValidateurProtocole.validerPort(portAudio);
        if (jeton == null || jeton.isBlank() || jeton.length() > 128) {
            throw new IllegalArgumentException("Jeton audio invalide");
        }
        this.appelId = appelId;
        this.utilisateur = utilisateurNormalise;
        this.destinataire = destinataireNormalise;
        this.hote = hote.trim();
        this.portAudio = portAudio;
        this.jeton = jeton;
        this.source = Objects.requireNonNull(source, "source");
        this.sortie = Objects.requireNonNull(sortie, "sortie");
    }

    public void demarrer() throws IOException {
        if (!actif.compareAndSet(false, true)) {
            throw new IllegalStateException("Le client audio est deja demarre");
        }
        DatagramSocket nouvelle = null;
        try {
            InetAddress adresse = InetAddress.getByName(hote);
            cible = new InetSocketAddress(adresse, portAudio);
            nouvelle = new DatagramSocket();
            nouvelle.setSoTimeout(200);
            socket = nouvelle;
        } catch (IOException | RuntimeException e) {
            actif.set(false);
            if (nouvelle != null) {
                nouvelle.close();
            }
            fermerRessources();
            if (e instanceof IOException io) {
                throw io;
            }
            throw new IOException("Initialisation audio impossible", e);
        }
        Thread emission = new Thread(this::boucleEmission, "client-audio-emission-" + appelId);
        emission.setDaemon(true);
        Thread reception = new Thread(this::boucleReception, "client-audio-reception-" + appelId);
        reception.setDaemon(true);
        threadEmission = emission;
        threadReception = reception;
        emission.start();
        reception.start();
    }

    private void boucleEmission() {
        byte[] tampon = new byte[ConfigurationAudio.OCTETS_PAR_BLOC];
        while (actif.get()) {
            int lus;
            try {
                lus = source.lire(tampon, 0, tampon.length);
            } catch (IOException | RuntimeException e) {
                if (actif.get()) {
                    LOG.debug("Lecture micro impossible : {}", e.getMessage());
                    dormir(10L);
                }
                continue;
            }
            if (lus <= 0) {
                dormir(5L);
                continue;
            }
            if (!actif.get() || microCoupe.get()) {
                continue;
            }
            DatagramSocket courante = socket;
            InetSocketAddress destination = cible;
            if (courante == null || destination == null || courante.isClosed()) {
                break;
            }
            try {
                byte[] donnees = Arrays.copyOf(tampon, lus);
                PaquetAudio paquet = new PaquetAudio(appelId, utilisateur, jeton, sequence.incrementAndGet(),
                        System.currentTimeMillis(), donnees);
                byte[] octets = CodecPaquetAudio.encoder(paquet);
                courante.send(new DatagramPacket(octets, octets.length, destination));
                paquetsEnvoyes.incrementAndGet();
            } catch (IOException | RuntimeException e) {
                if (actif.get()) {
                    LOG.debug("Envoi audio impossible : {}", e.getMessage());
                }
            }
        }
    }

    private void boucleReception() {
        byte[] tampon = new byte[2048];
        while (actif.get()) {
            DatagramSocket courante = socket;
            if (courante == null) {
                break;
            }
            try {
                DatagramPacket paquet = new DatagramPacket(tampon, tampon.length);
                courante.receive(paquet);
                PaquetAudio audio = CodecPaquetAudio.decoder(paquet.getData(), paquet.getOffset(), paquet.getLength());
                if (!appelId.equals(audio.appelId()) || !destinataire.equals(audio.expediteur())
                        || !jeton.equals(audio.jeton())) {
                    continue;
                }
                byte[] donnees = audio.donnees();
                sortie.ecrire(donnees, 0, donnees.length);
                paquetsRecus.incrementAndGet();
            } catch (SocketTimeoutException e) {
                continue;
            } catch (SocketException e) {
                if (actif.get()) {
                    LOG.debug("Socket audio fermee : {}", e.getMessage());
                }
                break;
            } catch (IOException e) {
                if (actif.get()) {
                    LOG.debug("Reception audio impossible : {}", e.getMessage());
                    dormir(5L);
                }
            } catch (IllegalArgumentException e) {
                LOG.debug("Paquet audio ignore : {}", e.getMessage());
            }
        }
    }

    public void couperMicrophone(boolean coupe) {
        microCoupe.set(coupe);
    }

    public boolean estMicrophoneCoupe() {
        return microCoupe.get();
    }

    public boolean estActif() {
        return actif.get();
    }

    public String getAppelId() {
        return appelId;
    }

    public String getDestinataire() {
        return destinataire;
    }

    public String getUtilisateur() {
        return utilisateur;
    }

    public long getPaquetsEnvoyes() {
        return paquetsEnvoyes.get();
    }

    public long getPaquetsRecus() {
        return paquetsRecus.get();
    }

    @Override
    public void close() {
        actif.set(false);
        DatagramSocket courante = socket;
        socket = null;
        if (courante != null) {
            courante.close();
        }
        fermerRessources();
        joindre(threadEmission);
        joindre(threadReception);
    }

    private void fermerRessources() {
        if (ressourcesFermees.compareAndSet(false, true)) {
            try {
                source.close();
            } catch (RuntimeException ignored) {
            }
            try {
                sortie.close();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void joindre(Thread thread) {
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static void dormir(long millisecondes) {
        try {
            Thread.sleep(millisecondes);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
