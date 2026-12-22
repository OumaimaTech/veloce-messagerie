package ma.ensi.messagerie.client.appels;

import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.commun.protocole.*;
import ma.ensi.messagerie.commun.service.*;
import ma.ensi.messagerie.video.FabriqueSessionVideo;
import ma.ensi.messagerie.video.SessionVideo;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static ma.ensi.messagerie.client.appels.EtatAppel.*;
import static ma.ensi.messagerie.commun.protocole.TypeSignalAppel.*;

/** Un appel à la fois. Les transitions sont synchronisées, les E/S restent hors du verrou. */
public final class GestionnaireAppels implements ClientListener, AutoCloseable {
    public static final long DELAI_SONNERIE_MS = 30_000;
    private final ClientService client;
    private final FabriqueSessionVideo cameras;
    private final long delai;
    private final ScheduledExecutorService commandes = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("appels").factory());
    private volatile EcouteurFacade ecouteur;
    private EtatAppel etat = LIBRE;
    private InfoAppel appel;
    private String pair;
    private ScheduledFuture<?> expiration;
    private SessionVideo video;
    private boolean cameraCoupee;

    public GestionnaireAppels(ClientService client, FabriqueSessionVideo cameras, EcouteurFacade ecouteur) {
        this(client, cameras, ecouteur, DELAI_SONNERIE_MS);
    }

    GestionnaireAppels(ClientService client, FabriqueSessionVideo cameras, EcouteurFacade ecouteur, long delai) {
        this.client = client;
        this.cameras = cameras;
        this.ecouteur = ecouteur;
        this.delai = delai;
        client.ajouterEcouteur(this);
    }

    public void setListener(EcouteurFacade listener) { ecouteur = listener; }
    public synchronized EtatAppel etat() { return etat; }

    public synchronized InfoAppel appeler(String destinataire, boolean video) {
        if (etat != LIBRE) throw new IllegalStateException("Un appel est déjà en cours ou le service est fermé");
        String moi = client.nomUtilisateurCourant();
        if (moi == null || moi.equals(destinataire)) throw new IllegalStateException("Destinataire indisponible");
        InfoAppel a = new InfoAppel(UUID.randomUUID().toString(), moi, destinataire, video);
        appel = a;
        pair = destinataire;
        etat = SORTANT;
        client.couperMicrophone(Boolean.getBoolean("veloce.microCoupe"));
        commandes.execute(() -> {
            if (!envoyer(a, destinataire, INVITATION)) {
                synchronized (this) {
                    if (appel == a && etat == SORTANT) finir(null, true);
                }
            }
        });
        expiration = commandes.schedule(() -> {
            synchronized (this) {
                if (appel == a && etat == SORTANT) finir(FIN, false);
            }
        }, delai, TimeUnit.MILLISECONDS);
        return a;
    }

    private boolean envoyer(InfoAppel a, String autre, TypeSignalAppel signal) {
        try {
            client.envoyerSignalAppel(autre, a.id(), signal, a.video());
            return true;
        } catch (ServiceClientException e) {
            return false;
        }
    }

    @Override public synchronized void onSignalAppel(DonneesSignalAppel signal) {
        if (etat == FERME || !signal.destinataire().equals(client.nomUtilisateurCourant())) return;
        if (signal.type() == INVITATION) {
            InfoAppel invitation = new InfoAppel(signal.appelId(), signal.appelant(),
                    signal.destinataire(), signal.video());
            if (etat != LIBRE) {
                if (!correspond(invitation.id()) || !signal.appelant().equals(pair))
                    commandes.execute(() -> envoyer(invitation, invitation.appelant(), REFUSE));
                return;
            }
            appel = invitation;
            pair = invitation.appelant();
            etat = ENTRANT;
            ecouteur.onAppelEntrant(invitation);
            return;
        }
        if (!correspond(signal.appelId()) || !signal.appelant().equals(pair)) return;
        switch (signal.type()) {
            case ACCEPTE -> {
                if (etat != SORTANT) return;
                annulerExpiration();
                etat = EN_COURS;
                InfoAppel a = appel;
                String autre = pair;
                ecouteur.onAppelAccepte(a);
                commandes.execute(() -> demarrer(a, autre));
            }
            case REFUSE -> { if (etat == SORTANT) finir(null, true); }
            case FIN -> finir(null, false);
            default -> { }
        }
    }

    public synchronized void accepter(String id) {
        if (etat != ENTRANT || !correspond(id)) return;
        InfoAppel a = appel;
        String autre = pair;
        etat = EN_COURS;
        client.couperMicrophone(Boolean.getBoolean("veloce.microCoupe"));
        commandes.execute(() -> {
            if (envoyer(a, autre, ACCEPTE)) demarrer(a, autre);
            else synchronized (this) { if (appel == a) finir(null, false); }
        });
    }

    private synchronized boolean correspond(String id) { return appel != null && appel.id().equals(id); }

    private void demarrer(InfoAppel a, String autre) {
        if (!correspond(a.id())) return;
        try {
            client.demarrerAppelAudio(autre, a.id());
        } catch (ServiceClientException e) {
            ecouteur.onInformation("Appel sans son : " + e.getMessage());
        }
        if (!a.video() || !correspond(a.id())) return;
        try {
            var canal = client.preparerCanalVideo(autre, a.id());
            if (!correspond(a.id())) return;
            SessionVideo session = cameras.demarrer(canal,
                    image -> { if (correspond(a.id())) ecouteur.onImageVideoDistante(a.id(), image); },
                    image -> { if (correspond(a.id())) ecouteur.onImageVideoLocale(image); });
            synchronized (this) {
                if (appel == a) {
                    video = session;
                    if (cameraCoupee) video.couperCamera(true);
                    return;
                }
            }
            session.close();
        } catch (IOException | ServiceClientException | IllegalArgumentException e) {
            ecouteur.onInformation("Vidéo indisponible : " + e.getMessage());
        }
    }

    public synchronized void refuser(String id) {
        if (etat == ENTRANT && correspond(id)) finir(REFUSE, false);
    }

    public synchronized void raccrocher(String id) {
        if (correspond(id)) finir(FIN, false);
    }

    public synchronized void couperMicro(boolean coupe) {
        if (appel != null) client.couperMicrophone(coupe);
    }

    public synchronized void couperCamera(boolean coupee) {
        if (appel == null || !appel.video()) return;
        cameraCoupee = coupee;
        if (video != null) video.couperCamera(coupee);
    }

    public synchronized boolean cameraCoupee() {
        return video == null ? cameraCoupee : video.estCameraCoupee();
    }

    private void annulerExpiration() {
        if (expiration != null) expiration.cancel(false);
        expiration = null;
    }

    private void finir(TypeSignalAppel signal, boolean refuse) {
        if (appel == null) return;
        InfoAppel a = appel;
        String autre = pair;
        SessionVideo ancienne = video;
        annulerExpiration();
        appel = null;
        pair = null;
        video = null;
        cameraCoupee = false;
        etat = LIBRE;
        commandes.execute(() -> {
            if (ancienne != null) ancienne.close();
            client.arreterAppelAudio();
            if (signal != null) envoyer(a, autre, signal);
        });
        if (refuse) ecouteur.onAppelRefuse(a);
        ecouteur.onAppelTermine(a.id());
    }

    @Override public synchronized void onListeConnectes(List<UtilisateurConnecte> liste) {
        if (appel != null && liste.stream().noneMatch(u -> pair.equals(u.nomUtilisateur()) && u.enLigne()))
            finir(null, false);
    }

    @Override public synchronized void onDeconnexion(CodeErreur code, String message) { finir(null, false); }

    @Override public synchronized void close() {
        if (etat == FERME) return;
        finir(FIN, false);
        etat = FERME;
        client.retirerEcouteur(this);
        commandes.shutdown();
    }
}
