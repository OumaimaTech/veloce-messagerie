package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodecPaquetAudio;
import ma.ensi.messagerie.commun.protocole.ConfigurationAudio;
import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;
import ma.ensi.messagerie.commun.protocole.PaquetAudio;
import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import ma.ensi.messagerie.commun.service.CaptureAudio;
import ma.ensi.messagerie.commun.service.LectureAudio;
import ma.ensi.messagerie.commun.service.SessionAudio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class ClientAudioReseau implements SessionAudio {

    private static final Logger LOG = LoggerFactory.getLogger(ClientAudioReseau.class);
    private static final int DELAI_CONNEXION_AUDIO_MS = 5_000;

    private final String appelId;
    private final String utilisateur;
    private final String destinataire;
    private final String hote;
    private final int portAudio;
    private final String jeton;
    private final CaptureAudio source;
    private final LectureAudio sortie;
    private final AtomicBoolean actif = new AtomicBoolean(false);
    private final AtomicBoolean microCoupe = new AtomicBoolean(false);
    private final AtomicBoolean ressourcesFermees = new AtomicBoolean(false);
    private final AtomicLong sequence = new AtomicLong();
    private final AtomicLong paquetsEnvoyes = new AtomicLong();
    private final AtomicLong paquetsRecus = new AtomicLong();
    private final Object verrouEcriture = new Object();

    private volatile Socket socket;
    private volatile DataInputStream fluxEntree;
    private volatile DataOutputStream fluxSortie;
    private volatile Thread threadEmission;
    private volatile Thread threadReception;

    public ClientAudioReseau(String appelId, String utilisateur, String destinataire, String hote, int portAudio,
                             String jeton, CaptureAudio source, LectureAudio sortie) {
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
        Socket nouvelle = null;
        try {
            InetAddress adresse = InetAddress.getByName(hote);
            nouvelle = new Socket();
            nouvelle.connect(new InetSocketAddress(adresse, portAudio), DELAI_CONNEXION_AUDIO_MS);
            nouvelle.setTcpNoDelay(true);
            DataOutputStream fluxSortie = new DataOutputStream(new BufferedOutputStream(nouvelle.getOutputStream()));
            DataInputStream fluxEntree = new DataInputStream(new BufferedInputStream(nouvelle.getInputStream()));
            socket = nouvelle;
            this.fluxSortie = fluxSortie;
            this.fluxEntree = fluxEntree;
        } catch (IOException | RuntimeException e) {
            actif.set(false);
            fermerSocket(nouvelle);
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
        boolean suspendu = true;
        while (actif.get()) {
            int lus;
            try {
                boolean coupe = microCoupe.get();
                if (coupe != suspendu) {
                    source.couperMicro(coupe);
                    suspendu = coupe;
                }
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
            if (!actif.get()) break;
            if (suspendu || microCoupe.get()) {
                // Le relais ne sait où envoyer le son qu'après le premier paquet.
                if (paquetsEnvoyes.get() > 0) continue;
                Arrays.fill(tampon, (byte) 0);
                lus = tampon.length;
            }
            DataOutputStream flux = fluxSortie;
            if (flux == null) {
                break;
            }
            try {
                byte[] donnees = Arrays.copyOf(tampon, lus);
                PaquetAudio paquet = new PaquetAudio(appelId, utilisateur, jeton, sequence.incrementAndGet(),
                        System.currentTimeMillis(), donnees);
                byte[] octets = CodecPaquetAudio.encoder(paquet);
                synchronized (verrouEcriture) {
                    flux.writeInt(octets.length);
                    flux.write(octets);
                    flux.flush();
                }
                paquetsEnvoyes.incrementAndGet();
            } catch (IOException | RuntimeException e) {
                if (actif.get()) {
                    LOG.debug("Envoi audio impossible : {}", e.getMessage());
                    signalerArret();
                }
                break;
            }
        }
    }

    private void boucleReception() {
        while (actif.get()) {
            DataInputStream flux = fluxEntree;
            if (flux == null) {
                break;
            }
            try {
                int longueur = flux.readInt();
                if (longueur <= 0 || longueur > ConstantesProtocole.TAILLE_MAX_PAQUET_AUDIO) {
                    break;
                }
                byte[] octets = new byte[longueur];
                flux.readFully(octets);
                PaquetAudio audio = CodecPaquetAudio.decoder(octets);
                if (!appelId.equals(audio.appelId()) || !destinataire.equals(audio.expediteur())
                        || !jeton.equals(audio.jeton())) {
                    continue;
                }
                byte[] donnees = audio.donnees();
                sortie.ecrire(donnees, 0, donnees.length);
                paquetsRecus.incrementAndGet();
            } catch (EOFException | SocketException e) {
                break;
            } catch (IOException e) {
                if (actif.get()) {
                    LOG.debug("Reception audio impossible : {}", e.getMessage());
                }
                break;
            } catch (IllegalArgumentException e) {
                LOG.debug("Paquet audio ignore : {}", e.getMessage());
            }
        }
        if (actif.get()) {
            signalerArret();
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
        fermerSocket(socket);
        socket = null;
        fermerRessources();
        joindre(threadEmission);
        joindre(threadReception);
        threadEmission = null;
        threadReception = null;
        fluxEntree = null;
        fluxSortie = null;
    }

    private void signalerArret() {
        actif.set(false);
        fermerSocket(socket);
        fermerRessources();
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

    private static void fermerSocket(Socket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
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
