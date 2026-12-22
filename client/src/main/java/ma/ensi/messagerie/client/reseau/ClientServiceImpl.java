package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.Commande;
import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.ResumeConversation;
import ma.ensi.messagerie.commun.media.CanalMedia;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
import ma.ensi.messagerie.commun.protocole.Reponse;
import ma.ensi.messagerie.commun.protocole.Requete;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import ma.ensi.messagerie.commun.service.ClientListener;
import ma.ensi.messagerie.commun.service.ClientService;
import ma.ensi.messagerie.commun.service.EtatConnexion;
import ma.ensi.messagerie.commun.service.ServiceClientException;
import ma.ensi.messagerie.commun.service.SessionAudio;
import ma.ensi.messagerie.commun.service.SessionVideo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public class ClientServiceImpl implements ClientService {

    private static final Logger LOG = LoggerFactory.getLogger(ClientServiceImpl.class);

    private final ConfigurationClient configuration;
    private final SSLContext contexteTls;
    private final FabriqueAudio fabriqueAudio;
    private final CopyOnWriteArrayList<ClientListener> ecouteurs = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<Long, CompletableFuture<Reponse>> enAttente = new ConcurrentHashMap<>();
    private final AtomicLong compteurRequetes = new AtomicLong();
    private final AtomicLong generation = new AtomicLong();
    private final Object verrou = new Object();
    private final Object verrouAudio = new Object();
    private final Object verrouVideo = new Object();

    private volatile ClientReseau reseau;
    private volatile SessionAudio sessionAudio;
    private volatile SessionVideo sessionVideo;
    private volatile boolean microCoupe;
    private volatile EtatConnexion etat = EtatConnexion.DECONNECTE;
    private volatile String adresse = "";
    private volatile int port;
    private volatile String nomUtilisateur;
    private volatile String nomComplet;
    private volatile String motDePasse;
    private volatile UtilisateurConnecte utilisateurCourant;
    private volatile boolean ferme;
    private volatile boolean deconnexionVolontaire;
    private volatile boolean sessionRemplacee;
    private volatile Thread threadReconnexion;
    private volatile ScheduledExecutorService planificateur;
    private volatile long derniereLatenceMs = -1L;

    public ClientServiceImpl() {
        this(ConfigurationClient.parDefaut(), null, TlsSupport.contexteClientParDefaut());
    }

    public ClientServiceImpl(ClientListener ecouteur) {
        this(ConfigurationClient.parDefaut(), ecouteur, TlsSupport.contexteClientParDefaut());
    }

    public ClientServiceImpl(ConfigurationClient configuration) {
        this(configuration, null, TlsSupport.contexteClientParDefaut());
    }

    public ClientServiceImpl(ClientListener ecouteur, ConfigurationClient configuration) {
        this(configuration, ecouteur, TlsSupport.contexteClientParDefaut());
    }

    public ClientServiceImpl(ConfigurationClient configuration, ClientListener ecouteur, SSLContext contexteTls) {
        this(configuration, ecouteur, contexteTls, FabriqueAudio.systeme());
    }

    public ClientServiceImpl(ConfigurationClient configuration, ClientListener ecouteur, SSLContext contexteTls,
                             FabriqueAudio fabriqueAudio) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.contexteTls = Objects.requireNonNull(contexteTls, "contexteTls");
        this.fabriqueAudio = Objects.requireNonNull(fabriqueAudio, "fabriqueAudio");
        if (ecouteur != null) {
            ecouteurs.add(ecouteur);
        }
    }

    @Override
    public void connecter(String adresse, int port) throws ServiceClientException {
        final String adresseNettoyee;
        try {
            ValidateurProtocole.validerAdresse(adresse);
            ValidateurProtocole.validerPort(port);
            adresseNettoyee = adresse.trim();
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.CONNEXION_ECHOUEE, e.getMessage(), e);
        }
        synchronized (verrou) {
            if (ferme) {
                throw new ServiceClientException(CodeErreur.SERVICE_FERME, CodeErreur.SERVICE_FERME.getLibelle());
            }
            if (etat != EtatConnexion.DECONNECTE) {
                throw new ServiceClientException(CodeErreur.REQUETE_INVALIDE,
                        "Le client est deja connecte ou en cours de connexion");
            }
            generation.incrementAndGet();
            deconnexionVolontaire = false;
            sessionRemplacee = false;
            utilisateurCourant = null;
            nomUtilisateur = null;
            nomComplet = null;
            motDePasse = null;
            this.adresse = adresseNettoyee;
            this.port = port;
            etat = EtatConnexion.CONNEXION;
        }
        ClientReseau nouveau = null;
        try {
            nouveau = ouvrirReseau();
            synchronized (verrou) {
                if (deconnexionVolontaire || ferme) {
                    nouveau.deconnecter();
                    etat = ferme ? EtatConnexion.FERME : EtatConnexion.DECONNECTE;
                    throw new ServiceClientException(CodeErreur.CONNEXION_ECHOUEE, "Connexion annulee");
                }
                reseau = nouveau;
            }
            nouveau.ecouterServeur();
            Reponse verification = envoyerEtAttendre(nouveau, Requete.ping(prochainId()),
                    configuration.delaiReponseMs());
            if (verification.type() != ma.ensi.messagerie.commun.protocole.TypeReponse.PONG) {
                throw new ServiceClientException(CodeErreur.ERREUR_INTERNE, "Reponse de verification invalide");
            }
            synchronized (verrou) {
                if (reseau != nouveau || deconnexionVolontaire || ferme) {
                    throw new ServiceClientException(CodeErreur.CONNEXION_ECHOUEE, "Connexion annulee");
                }
                etat = EtatConnexion.CONNECTE;
            }
        } catch (ServiceClientException e) {
            if (nouveau != null) {
                nouveau.deconnecter();
            }
            synchronized (verrou) {
                if (reseau == nouveau) {
                    reseau = null;
                }
                if (etat == EtatConnexion.CONNEXION || etat == EtatConnexion.CONNECTE) {
                    etat = EtatConnexion.DECONNECTE;
                }
            }
            if (e.getCode() == CodeErreur.SERVICE_FERME) {
                throw e;
            }
            throw new ServiceClientException(CodeErreur.CONNEXION_ECHOUEE,
                    "Connexion refusee par le serveur : " + messageDe(e), e);
        } catch (IOException | RuntimeException e) {
            if (nouveau != null) {
                nouveau.deconnecter();
            }
            synchronized (verrou) {
                if (reseau == nouveau) {
                    reseau = null;
                }
                if (etat == EtatConnexion.CONNEXION || etat == EtatConnexion.CONNECTE) {
                    etat = EtatConnexion.DECONNECTE;
                }
            }
            throw new ServiceClientException(CodeErreur.CONNEXION_ECHOUEE,
                    "Impossible de se connecter au serveur : " + messageDe(e), e);
        }
    }

    private ClientReseau ouvrirReseau() throws IOException {
        ClientReseau nouveau = new ClientReseau(contexteTls);
        nouveau.setEcouteurReponse(reponse -> surReponse(nouveau, reponse));
        nouveau.setEcouteurDeconnexion((source, cause) -> surPerteConnexion(source, cause));
        nouveau.connecterAuServeur(adresse, port);
        return nouveau;
    }

    @Override
    public void inscrire(String nomComplet, String nomUtilisateur, String motDePasse) throws ServiceClientException {
        inscrire(nomComplet, nomUtilisateur, motDePasse, "");
    }

    @Override
    public void inscrire(String nomComplet, String nomUtilisateur, String motDePasse, String telephone)
            throws ServiceClientException {
        verifierEtat(EtatConnexion.CONNECTE, "Le client doit etre connecte avant l'inscription");
        final String nomCompletValide;
        final String nomNormalise;
        try {
            nomCompletValide = ValidateurProtocole.validerNomComplet(nomComplet);
            nomNormalise = ValidateurProtocole.normaliserNomUtilisateur(nomUtilisateur);
            ValidateurProtocole.validerNomUtilisateur(nomNormalise);
            ValidateurProtocole.validerMotDePasse(motDePasse);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.DONNEES_INVALIDES, e.getMessage(), e);
        }
        final String telephoneNormalise;
        try {
            telephoneNormalise = telephone == null || telephone.isBlank()
                    ? ""
                    : ValidateurProtocole.normaliserTelephone(telephone);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.TELEPHONE_INVALIDE, e.getMessage(), e);
        }
        Reponse reponse = executer(Requete.inscription(prochainId(), nomCompletValide, nomNormalise, motDePasse,
                telephoneNormalise));
        verifierSucces(reponse);
    }

    @Override
    public void creerCompte(String prenom, String nom, String motDePasse, String telephone)
            throws ServiceClientException {
        verifierEtat(EtatConnexion.CONNECTE, "Le client doit etre connecte avant l'inscription");
        verifierSucces(executer(Requete.creationCompte(prochainId(), prenom, nom, motDePasse, telephone)));
    }

    @Override
    public void authentifier(String nomUtilisateur, String motDePasse) throws ServiceClientException {
        verifierEtat(EtatConnexion.CONNECTE, "Le client doit etre connecte avant l'authentification");
        if (motDePasse == null) {
            throw new ServiceClientException(CodeErreur.DONNEES_INVALIDES, "Le mot de passe est obligatoire");
        }
        final String nomNormalise;
        try {
            nomNormalise = ValidateurProtocole.normaliserNomUtilisateur(nomUtilisateur);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.IDENTIFIANTS_INVALIDES,
                    CodeErreur.IDENTIFIANTS_INVALIDES.getLibelle(), e);
        }
        if (nomNormalise.isEmpty()) {
            throw new ServiceClientException(CodeErreur.IDENTIFIANTS_INVALIDES,
                    CodeErreur.IDENTIFIANTS_INVALIDES.getLibelle());
        }
        Reponse reponse = executer(Requete.connexion(prochainId(), nomNormalise, motDePasse));
        finaliserAuthentification(reponse, motDePasse);
    }

    @Override
    public void authentifierParTelephone(String telephone, String motDePasse) throws ServiceClientException {
        verifierEtat(EtatConnexion.CONNECTE, "Le client doit etre connecte avant l'authentification");
        if (motDePasse == null) {
            throw new ServiceClientException(CodeErreur.DONNEES_INVALIDES, "Le mot de passe est obligatoire");
        }
        final String telephoneNormalise;
        try {
            telephoneNormalise = ValidateurProtocole.normaliserTelephone(telephone);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.TELEPHONE_INVALIDE, e.getMessage(), e);
        }
        Reponse reponse = executer(Requete.connexionTelephone(prochainId(), telephoneNormalise, motDePasse));
        finaliserAuthentification(reponse, motDePasse);
    }

    @Override
    public void demanderCodeSms(String telephone) throws ServiceClientException {
        verifierConnecte();
        final String telephoneNormalise;
        try {
            telephoneNormalise = ValidateurProtocole.normaliserTelephone(telephone);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.TELEPHONE_INVALIDE, e.getMessage(), e);
        }
        Reponse reponse = executer(Requete.demanderCodeSms(prochainId(), telephoneNormalise));
        verifierSucces(reponse);
        notifier(ecouteur -> ecouteur.onCodeSmsEnvoye(telephoneNormalise));
    }

    @Override
    public void authentifierParSms(String telephone, String codeSms) throws ServiceClientException {
        verifierEtat(EtatConnexion.CONNECTE, "Le client doit etre connecte avant l'authentification");
        final String telephoneNormalise;
        final String codeNormalise;
        try {
            telephoneNormalise = ValidateurProtocole.normaliserTelephone(telephone);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.TELEPHONE_INVALIDE, e.getMessage(), e);
        }
        try {
            codeNormalise = ValidateurProtocole.normaliserCodeSms(codeSms);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.CODE_SMS_INVALIDE, e.getMessage(), e);
        }
        Reponse reponse = executer(Requete.connexionSms(prochainId(), telephoneNormalise, codeNormalise));
        finaliserAuthentification(reponse, null);
    }

    @Override
    public void verifierTelephone(String telephone, String codeSms) throws ServiceClientException {
        verifierAuthentifie();
        final String telephoneNormalise;
        final String codeNormalise;
        try {
            telephoneNormalise = ValidateurProtocole.normaliserTelephone(telephone);
            codeNormalise = ValidateurProtocole.normaliserCodeSms(codeSms);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.DONNEES_INVALIDES, e.getMessage(), e);
        }
        Reponse reponse = executer(Requete.verifierTelephone(prochainId(), telephoneNormalise, codeNormalise));
        verifierSucces(reponse);
        UtilisateurConnecte utilisateur = reponse.utilisateur();
        if (utilisateur != null) {
            synchronized (verrou) {
                this.utilisateurCourant = utilisateur;
                this.nomUtilisateur = utilisateur.nomUtilisateur();
                this.nomComplet = utilisateur.nomComplet();
            }
        }
        notifier(ecouteur -> ecouteur.onTelephoneVerifie(telephoneNormalise));
    }

    private void finaliserAuthentification(Reponse reponse, String motDePasseAStocker)
            throws ServiceClientException {
        verifierSucces(reponse);
        UtilisateurConnecte utilisateur = reponse.utilisateur();
        if (utilisateur == null) {
            throw new ServiceClientException(CodeErreur.ERREUR_INTERNE, "Reponse d'authentification invalide");
        }
        ClientReseau courant = reseau;
        synchronized (verrou) {
            if (courant == null || courant != reseau || !courant.estConnecte()) {
                throw new ServiceClientException(CodeErreur.CONNEXION_PERDUE, "Connexion perdue pendant l'authentification");
            }
            this.nomUtilisateur = utilisateur.nomUtilisateur();
            this.nomComplet = utilisateur.nomComplet();
            this.utilisateurCourant = utilisateur;
            this.motDePasse = configuration.reconnexionAutomatique() ? motDePasseAStocker : null;
            etat = EtatConnexion.AUTHENTIFIE;
        }
        demarrerPings();
        notifier(ecouteur -> ecouteur.onConnexion(utilisateur.nomUtilisateur()));
        List<UtilisateurConnecte> connectes = reponse.connectes();
        if (connectes != null) {
            notifier(ecouteur -> ecouteur.onListeConnectes(connectes));
        }
    }

    @Override
    public void deconnecter() {
        fermerAudioActif();
        fermerVideoActif();
        ClientReseau courant;
        synchronized (verrou) {
            generation.incrementAndGet();
            deconnexionVolontaire = true;
            Thread reconnexion = threadReconnexion;
            if (reconnexion != null) {
                reconnexion.interrupt();
            }
            courant = reseau;
            reseau = null;
            etat = ferme ? EtatConnexion.FERME : EtatConnexion.DECONNECTE;
            nomUtilisateur = null;
            nomComplet = null;
            motDePasse = null;
            utilisateurCourant = null;
        }
        arreterPings();
        if (courant != null) {
            if (courant.estConnecte()) {
                try {
                    courant.envoyerMessage(Requete.deconnexion(prochainId()));
                } catch (IOException ignored) {
                }
            }
            courant.deconnecter();
        }
        echecsEnAttente(new ServiceClientException(CodeErreur.CONNEXION_PERDUE, "Deconnexion"));
    }

    @Override
    public boolean estConnecte() {
        EtatConnexion courant = etat;
        return courant == EtatConnexion.CONNECTE || courant == EtatConnexion.AUTHENTIFIE;
    }

    @Override
    public boolean estAuthentifie() {
        return etat == EtatConnexion.AUTHENTIFIE && nomUtilisateur != null;
    }

    @Override
    public String nomUtilisateurCourant() {
        return nomUtilisateur;
    }

    @Override
    public String nomCompletCourant() {
        return nomComplet;
    }

    @Override
    public String numeroTelephoneCourant() {
        UtilisateurConnecte courant = utilisateurCourant;
        return courant == null || courant.numeroTelephone() == null ? "" : courant.numeroTelephone();
    }

    @Override
    public boolean telephoneVerifie() {
        UtilisateurConnecte courant = utilisateurCourant;
        return courant != null && courant.telephoneVerifie();
    }

    @Override
    public EtatConnexion etatConnexion() {
        return etat;
    }

    @Override
    public DonneesMessage envoyerMessage(String destinataire, String contenu) throws ServiceClientException {
        verifierAuthentifie();
        final String destinataireNormalise;
        try {
            destinataireNormalise = ValidateurProtocole.normaliserNomUtilisateur(destinataire);
            ValidateurProtocole.validerNomUtilisateur(destinataireNormalise);
            ValidateurProtocole.validerContenu(contenu);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.DONNEES_INVALIDES, e.getMessage(), e);
        }
        Reponse reponse = executer(Requete.envoyerMessage(prochainId(), destinataireNormalise, contenu));
        verifierSucces(reponse);
        if (reponse.donneesMessage() == null) {
            throw new ServiceClientException(CodeErreur.ERREUR_INTERNE, "Reponse du serveur incomplete");
        }
        return reponse.donneesMessage();
    }

    @Override
    public void marquerCommeLu(long idMessage) throws ServiceClientException {
        verifierAuthentifie();
        if (idMessage <= 0) {
            throw new ServiceClientException(CodeErreur.DONNEES_INVALIDES, "Identifiant de message invalide");
        }
        Reponse reponse = executer(Requete.marquerLu(prochainId(), idMessage));
        verifierSucces(reponse);
    }

    @Override
    public void supprimerMessage(long idMessage) throws ServiceClientException {
        verifierAuthentifie();
        verifierSucces(executer(Requete.supprimerMessage(prochainId(), idMessage)));
    }

    @Override
    public void masquerMessage(long idMessage) throws ServiceClientException {
        verifierAuthentifie();
        verifierSucces(executer(Requete.masquerMessage(prochainId(), idMessage)));
    }

    @Override
    public void marquerConversationLue(String contact) throws ServiceClientException {
        verifierAuthentifie();
        verifierSucces(executer(Requete.marquerConversationLue(prochainId(), contact)));
    }

    @Override
    public List<ResumeConversation> conversations() throws ServiceClientException {
        verifierAuthentifie();
        Reponse reponse = executer(Requete.listeConversations(prochainId()));
        verifierSucces(reponse);
        return reponse.conversations() == null ? List.of() : List.copyOf(reponse.conversations());
    }

    @Override
    public List<DonneesMessage> historique(String contact, long avantId) throws ServiceClientException {
        verifierAuthentifie();
        Reponse reponse = executer(Requete.historique(prochainId(), contact, avantId));
        verifierSucces(reponse);
        return reponse.messages() == null ? List.of() : List.copyOf(reponse.messages());
    }

    @Override
    public Reponse commander(Commande commande) throws ServiceClientException {
        verifierAuthentifie();
        ClientReseau courant = reseau;
        if (courant == null || !courant.estConnecte()) {
            throw new ServiceClientException(CodeErreur.CONNEXION_PERDUE, "Aucune connexion active");
        }
        Reponse reponse = envoyerEtAttendre(courant, Requete.commande(prochainId(), commande),
                ConstantesProtocole.DELAI_FICHIER_MS);
        verifierSucces(reponse);
        return reponse;
    }

    @Override
    public void demanderListeConnectes() throws ServiceClientException {
        verifierAuthentifie();
        Reponse reponse = executer(Requete.listeConnectes(prochainId()));
        verifierSucces(reponse);
        List<UtilisateurConnecte> connectes = reponse.connectes() == null ? List.of() : reponse.connectes();
        notifier(ecouteur -> ecouteur.onListeConnectes(connectes));
    }

    @Override
    public void envoyerSignalAppel(String destinataire, String appelId, TypeSignalAppel type, boolean video)
            throws ServiceClientException {
        verifierAuthentifie();
        final DonneesSignalAppel signal;
        try {
            String destinataireNormalise = ValidateurProtocole.normaliserNomUtilisateur(destinataire);
            if (type == null) {
                throw new IllegalArgumentException("Le type de signal est obligatoire");
            }
            signal = new DonneesSignalAppel(appelId == null ? "" : appelId.trim(), type, nomUtilisateur,
                    destinataireNormalise, video, System.currentTimeMillis());
            ValidateurProtocole.validerSignal(signal);
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.SIGNAL_INVALIDE, e.getMessage(), e);
        }
        Reponse reponse = executer(Requete.signalAppel(prochainId(), signal));
        verifierSucces(reponse);
    }

    @Override
    public SessionAudio demarrerAppelAudio(String destinataire, String appelId) throws ServiceClientException {
        verifierAuthentifie();
        final String destinataireNormalise;
        final String appelNormalise;
        try {
            destinataireNormalise = ValidateurProtocole.normaliserNomUtilisateur(destinataire);
            ValidateurProtocole.validerNomUtilisateur(destinataireNormalise);
            appelNormalise = appelId == null ? "" : appelId.trim();
            ValidateurProtocole.validerIdentifiantAppel(appelNormalise);
            if (destinataireNormalise.equals(nomUtilisateur)) {
                throw new IllegalArgumentException("Le destinataire doit etre different de l'appelant");
            }
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.APPEL_AUDIO_INVALIDE, e.getMessage(), e);
        }
        final String utilisateurCourantNom = nomUtilisateur;
        Reponse reponse = executer(Requete.preparerAudio(prochainId(), destinataireNormalise, appelNormalise));
        verifierSucces(reponse);
        String jeton = reponse.jetonAudio();
        int portAudio = reponse.portAudio();
        if (jeton == null || jeton.isBlank() || portAudio < 1 || portAudio > 65_535) {
            throw new ServiceClientException(CodeErreur.AUDIO_INDISPONIBLE, "Canal audio indisponible");
        }
        ClientAudioReseau audio;
        try {
            audio = fabriqueAudio.creer(appelNormalise, utilisateurCourantNom, destinataireNormalise, adresse,
                    portAudio, jeton);
        } catch (IOException | RuntimeException e) {
            throw new ServiceClientException(CodeErreur.AUDIO_INDISPONIBLE,
                    "Peripherique audio indisponible : " + messageDe(e), e);
        }
        fermerAudioActif();
        fermerVideoActif();
        audio.couperMicrophone(microCoupe);
        try {
            audio.demarrer();
        } catch (IOException e) {
            audio.close();
            throw new ServiceClientException(CodeErreur.AUDIO_INDISPONIBLE,
                    "Impossible de demarrer l'audio : " + messageDe(e), e);
        }
        synchronized (verrouAudio) {
            audio.couperMicrophone(microCoupe);
            sessionAudio = audio;
        }
        return audio;
    }

    @Override
    public SessionAudio appelAudioActif() {
        SessionAudio courant = sessionAudio;
        return courant != null && courant.estActif() ? courant : null;
    }

    @Override
    public void couperMicrophone(boolean coupe) {
        synchronized (verrouAudio) {
            microCoupe = coupe;
            if (sessionAudio != null) sessionAudio.couperMicrophone(coupe);
        }
    }

    @Override
    public boolean microphoneCoupe() {
        return microCoupe;
    }

    @Override
    public void arreterAppelAudio() {
        fermerAudioActif();
        fermerVideoActif();
    }

    private void fermerAudioActif() {
        SessionAudio aFermer;
        synchronized (verrouAudio) {
            aFermer = sessionAudio;
            sessionAudio = null;
        }
        if (aFermer != null) {
            try {
                aFermer.close();
            } catch (RuntimeException e) {
                LOG.debug("Fermeture audio impossible : {}", e.getMessage());
            }
        }
    }

    @Override
    public CanalMedia preparerCanalVideo(String destinataire, String appelId) throws ServiceClientException {
        verifierAuthentifie();
        final String destinataireNormalise;
        final String appelNormalise;
        try {
            destinataireNormalise = ValidateurProtocole.normaliserNomUtilisateur(destinataire);
            ValidateurProtocole.validerNomUtilisateur(destinataireNormalise);
            appelNormalise = appelId == null ? "" : appelId.trim();
            ValidateurProtocole.validerIdentifiantAppel(appelNormalise);
            if (destinataireNormalise.equals(nomUtilisateur)) {
                throw new IllegalArgumentException("Le destinataire doit etre different de l'appelant");
            }
        } catch (IllegalArgumentException e) {
            throw new ServiceClientException(CodeErreur.APPEL_VIDEO_INVALIDE, e.getMessage());
        }
        final String utilisateurCourantNom = nomUtilisateur;
        Reponse reponse = executer(Requete.preparerVideo(prochainId(), destinataireNormalise, appelNormalise));
        verifierSucces(reponse);
        String jeton = reponse.jetonVideo();
        int portVideo = reponse.portVideo();
        if (jeton == null || jeton.isBlank() || portVideo < 1 || portVideo > 65_535) {
            throw new ServiceClientException(CodeErreur.VIDEO_INDISPONIBLE, "Canal video indisponible");
        }
        return new CanalMedia(adresse, portVideo, jeton, appelNormalise, utilisateurCourantNom, destinataireNormalise);
    }

    @Override
    public SessionVideo demarrerAppelVideo(String destinataire, String appelId) throws ServiceClientException {
        CanalMedia canal = preparerCanalVideo(destinataire, appelId);
        fermerVideoActif();
        SessionVideo video = new SessionVideoActif(canal.appelId(), canal.utilisateur(), canal.destinataire());
        synchronized (verrouVideo) {
            sessionVideo = video;
        }
        return video;
    }

    @Override
    public SessionVideo appelVideoActif() {
        SessionVideo courant = sessionVideo;
        return courant != null && courant.estActif() ? courant : null;
    }

    @Override
    public void arreterAppelVideo() {
        fermerVideoActif();
    }

    private void fermerVideoActif() {
        SessionVideo aFermer;
        synchronized (verrouVideo) {
            aFermer = sessionVideo;
            sessionVideo = null;
        }
        if (aFermer != null) {
            try {
                aFermer.close();
            } catch (RuntimeException e) {
                LOG.debug("Fermeture video impossible : {}", e.getMessage());
            }
        }
    }

    private static final class SessionVideoActif implements SessionVideo {

        private final String appelId;
        private final String utilisateur;
        private final String destinataire;
        private volatile boolean actif = true;

        SessionVideoActif(String appelId, String utilisateur, String destinataire) {
            this.appelId = appelId;
            this.utilisateur = utilisateur;
            this.destinataire = destinataire;
        }

        @Override
        public String getAppelId() {
            return appelId;
        }

        @Override
        public String getDestinataire() {
            return destinataire;
        }

        @Override
        public String getUtilisateur() {
            return utilisateur;
        }

        @Override
        public boolean estActif() {
            return actif;
        }

        @Override
        public void close() {
            actif = false;
        }
    }

    @Override
    public long mesurerLatence() throws ServiceClientException {
        verifierConnecte();
        long debut = System.nanoTime();
        Reponse reponse = executer(Requete.ping(prochainId()));
        verifierSucces(reponse);
        if (reponse.type() != ma.ensi.messagerie.commun.protocole.TypeReponse.PONG) {
            throw new ServiceClientException(CodeErreur.ERREUR_INTERNE, "Reponse de ping invalide");
        }
        long duree = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - debut);
        derniereLatenceMs = Math.max(0L, duree);
        return derniereLatenceMs;
    }

    @Override
    public long derniereLatenceMs() {
        return derniereLatenceMs;
    }

    @Override
    public void ajouterEcouteur(ClientListener ecouteur) {
        if (ecouteur != null) {
            ecouteurs.addIfAbsent(ecouteur);
        }
    }

    @Override
    public void retirerEcouteur(ClientListener ecouteur) {
        if (ecouteur != null) {
            ecouteurs.remove(ecouteur);
        }
    }

    @Override
    public void close() {
        synchronized (verrou) {
            if (ferme) {
                return;
            }
        }
        deconnecter();
        synchronized (verrou) {
            generation.incrementAndGet();
            ferme = true;
            etat = EtatConnexion.FERME;
        }
    }

    private Reponse executer(Requete requete) throws ServiceClientException {
        ClientReseau courant = reseau;
        if (courant == null || !courant.estConnecte()) {
            throw new ServiceClientException(CodeErreur.CONNEXION_PERDUE, "Aucune connexion active");
        }
        return envoyerEtAttendre(courant, requete, configuration.delaiReponseMs());
    }

    private Reponse envoyerEtAttendre(ClientReseau courant, Requete requete, long delaiMs)
            throws ServiceClientException {
        CompletableFuture<Reponse> future = new CompletableFuture<>();
        enAttente.put(requete.id(), future);
        try {
            courant.envoyerMessage(requete);
            return future.get(delaiMs, TimeUnit.MILLISECONDS);
        } catch (IOException e) {
            enAttente.remove(requete.id(), future);
            throw new ServiceClientException(CodeErreur.CONNEXION_PERDUE, "Connexion perdue lors de l'envoi", e);
        } catch (TimeoutException e) {
            enAttente.remove(requete.id(), future);
            throw new ServiceClientException(CodeErreur.DELAI_DEPASSE, CodeErreur.DELAI_DEPASSE.getLibelle(), e);
        } catch (InterruptedException e) {
            enAttente.remove(requete.id(), future);
            Thread.currentThread().interrupt();
            throw new ServiceClientException(CodeErreur.ERREUR_INTERNE, "Operation interrompue", e);
        } catch (ExecutionException e) {
            enAttente.remove(requete.id(), future);
            Throwable cause = e.getCause();
            if (cause instanceof ServiceClientException exception) {
                throw exception;
            }
            throw new ServiceClientException(CodeErreur.CONNEXION_PERDUE, messageDe(cause), cause);
        }
    }

    private void surReponse(ClientReseau source, Reponse reponse) {
        if (source == null || reponse == null || source != reseau) {
            return;
        }
        long id = reponse.id();
        if (id > 0) {
            CompletableFuture<Reponse> future = enAttente.remove(id);
            if (future != null) {
                future.complete(reponse);
            }
        }
        switch (reponse.type()) {
            case MESSAGE_RECU -> {
                if (reponse.donneesMessage() != null) {
                    notifier(ecouteur -> ecouteur.onMessageRecu(reponse.donneesMessage()));
                }
            }
            case ACCUSE_LIVRAISON -> notifier(ecouteur -> ecouteur.onMessageLivre(reponse.idMessage()));
            case ACCUSE_LECTURE -> notifier(ecouteur -> ecouteur.onMessageLu(reponse.idMessage()));
            case MESSAGE_SUPPRIME -> notifier(ecouteur -> ecouteur.onMessageSupprime(reponse.idMessage()));
            case MESSAGE_MODIFIE -> {
                if (reponse.donneesMessage() != null) {
                    notifier(ecouteur -> ecouteur.onMessageModifie(reponse.donneesMessage()));
                }
            }
            case CONVERSATION_MODIFIEE -> {
                if (reponse.conversations() != null) {
                    reponse.conversations().forEach(c -> notifier(ecouteur -> ecouteur.onConversationModifiee(c)));
                }
            }
            case CONVERSATION_SUPPRIMEE -> notifier(ecouteur -> ecouteur.onConversationSupprimee(reponse.message()));
            case LISTE_CONNECTES -> {
                if (id == 0) {
                    List<UtilisateurConnecte> liste = reponse.connectes() == null ? List.of() : reponse.connectes();
                    notifier(ecouteur -> ecouteur.onListeConnectes(liste));
                }
            }
            case SIGNAL_APPEL -> {
                if (reponse.signal() != null) {
                    notifier(ecouteur -> ecouteur.onSignalAppel(reponse.signal()));
                }
            }
            case SESSION_REMPLACEE -> traiterSessionRemplacee(reponse);
            case ERREUR -> {
                if (id == 0) {
                    notifier(ecouteur -> ecouteur.onErreur(reponse.codeErreur(), reponse.message()));
                }
            }
            default -> {
            }
        }
    }

    private void surPerteConnexion(ClientReseau source, Throwable cause) {
        if (source == null) {
            return;
        }
        synchronized (verrou) {
            if (source != reseau) {
                return;
            }
            reseau = null;
        }
        source.deconnecter();
        fermerAudioActif();
        fermerVideoActif();
        echecsEnAttente(new ServiceClientException(CodeErreur.CONNEXION_PERDUE, "Connexion perdue", cause));
        arreterPings();
        boolean relancer = false;
        boolean notifierPerte = false;
        long generationReconnexion = 0L;
        synchronized (verrou) {
            if (ferme || deconnexionVolontaire || sessionRemplacee) {
                if (etat != EtatConnexion.FERME) {
                    etat = EtatConnexion.DECONNECTE;
                }
                return;
            }
            Thread existante = threadReconnexion;
            if (existante != null && existante.isAlive() && existante != Thread.currentThread()) {
                if (etat != EtatConnexion.RECONNEXION) {
                    etat = EtatConnexion.RECONNEXION;
                }
                return;
            }
            EtatConnexion courant = etat;
            if (courant == EtatConnexion.CONNEXION) {
                etat = EtatConnexion.DECONNECTE;
                return;
            }
            if (courant == EtatConnexion.RECONNEXION) {
                return;
            }
            if (courant == EtatConnexion.AUTHENTIFIE && configuration.reconnexionAutomatique()
                    && nomUtilisateur != null && motDePasse != null) {
                etat = EtatConnexion.RECONNEXION;
                generationReconnexion = generation.get();
                relancer = true;
            } else {
                etat = EtatConnexion.DECONNECTE;
                nomUtilisateur = null;
                nomComplet = null;
                motDePasse = null;
                utilisateurCourant = null;
                notifierPerte = courant == EtatConnexion.AUTHENTIFIE || courant == EtatConnexion.CONNECTE;
            }
        }
        if (relancer) {
            LOG.info("Connexion perdue, reconnexion automatique en cours");
            lancerReconnexion(generationReconnexion);
        } else if (notifierPerte) {
            LOG.info("Connexion perdue : {}", cause == null ? "cause inconnue" : cause.getMessage());
            notifier(ecouteur -> ecouteur.onDeconnexion(CodeErreur.CONNEXION_PERDUE,
                    "Connexion au serveur perdue"));
        }
    }

    private void lancerReconnexion(long generationAttendue) {
        Thread thread = new Thread(() -> boucleReconnexion(generationAttendue), "client-reconnexion");
        thread.setDaemon(true);
        synchronized (verrou) {
            if (arretReconnexion(generationAttendue)) {
                return;
            }
            threadReconnexion = thread;
        }
        thread.start();
    }

    private void boucleReconnexion(long generationAttendue) {
        boolean reussi = false;
        CodeErreur codeEchec = CodeErreur.CONNEXION_PERDUE;
        String messageEchec = "Reconnexion impossible";
        long delai = configuration.delaiInitialReconnexionMs();
        try {
            for (int tentative = 1; tentative <= configuration.tentativesReconnexion()
                    && !arretReconnexion(generationAttendue); tentative++) {
                if (!dormir(delai) || arretReconnexion(generationAttendue)) {
                    break;
                }
                ClientReseau nouveau = null;
                try {
                    nouveau = ouvrirReseau();
                    synchronized (verrou) {
                        if (arretReconnexion(generationAttendue)) {
                            nouveau.deconnecter();
                            break;
                        }
                        reseau = nouveau;
                    }
                    nouveau.ecouterServeur();
                    Reponse reponse = envoyerEtAttendre(nouveau,
                            Requete.connexion(prochainId(), nomUtilisateur, motDePasse),
                            configuration.delaiReponseMs());
                    if (!reponse.succes()) {
                        CodeErreur code = reponse.codeErreur() == null
                                ? CodeErreur.CONNEXION_PERDUE
                                : reponse.codeErreur();
                        codeEchec = code;
                        messageEchec = reponse.message();
                        if (code == CodeErreur.SESSION_REMPLACEE || code == CodeErreur.IDENTIFIANTS_INVALIDES
                                || code == CodeErreur.DONNEES_INVALIDES) {
                            synchronized (verrou) {
                                if (reseau == nouveau) {
                                    reseau = null;
                                }
                            }
                            nouveau.deconnecter();
                            break;
                        }
                        throw new ServiceClientException(code, reponse.message());
                    }
                    UtilisateurConnecte utilisateur = reponse.utilisateur();
                    if (utilisateur == null) {
                        throw new ServiceClientException(CodeErreur.ERREUR_INTERNE,
                                "Reponse d'authentification invalide");
                    }
                    synchronized (verrou) {
                        if (arretReconnexion(generationAttendue)) {
                            break;
                        }
                        utilisateurCourant = utilisateur;
                        nomUtilisateur = utilisateur.nomUtilisateur();
                        nomComplet = utilisateur.nomComplet();
                        etat = EtatConnexion.AUTHENTIFIE;
                    }
                    demarrerPings();
                    reussi = true;
                    LOG.info("Reconnexion automatique reussie pour {}", utilisateur.nomUtilisateur());
                    notifier(ecouteur -> ecouteur.onReconnexion(true));
                    notifier(ecouteur -> ecouteur.onConnexion(utilisateur.nomUtilisateur()));
                    List<UtilisateurConnecte> connectes = reponse.connectes();
                    if (connectes != null) {
                        notifier(ecouteur -> ecouteur.onListeConnectes(connectes));
                    }
                    return;
                } catch (Exception e) {
                    LOG.debug("Tentative de reconnexion {} echouee : {}", tentative, e.getMessage());
                    if (nouveau != null) {
                        synchronized (verrou) {
                            if (reseau == nouveau) {
                                reseau = null;
                            }
                        }
                        nouveau.deconnecter();
                    }
                    if (arretReconnexion(generationAttendue)) {
                        break;
                    }
                    echecsEnAttente(new ServiceClientException(CodeErreur.CONNEXION_PERDUE, "Connexion perdue"));
                    synchronized (verrou) {
                        if (!arretReconnexion(generationAttendue)) {
                            etat = EtatConnexion.RECONNEXION;
                        }
                    }
                    if (Thread.currentThread().isInterrupted()) {
                        break;
                    }
                    delai = Math.min(Math.max(delai * 2L, 1L), configuration.delaiMaxReconnexionMs());
                }
            }
        } finally {
            boolean notifierEchec = false;
            CodeErreur codeFinal = codeEchec;
            String messageFinal = messageEchec;
            ClientReseau aFermer = null;
            synchronized (verrou) {
                if (threadReconnexion == Thread.currentThread()) {
                    threadReconnexion = null;
                }
                if (generation.get() == generationAttendue && !reussi) {
                    aFermer = reseau;
                    reseau = null;
                    if (sessionRemplacee) {
                        codeFinal = CodeErreur.SESSION_REMPLACEE;
                        messageFinal = CodeErreur.SESSION_REMPLACEE.getLibelle();
                    }
                    if (deconnexionVolontaire || ferme) {
                        if (!ferme) {
                            etat = EtatConnexion.DECONNECTE;
                        }
                    } else {
                        etat = EtatConnexion.DECONNECTE;
                        nomUtilisateur = null;
                        nomComplet = null;
                        motDePasse = null;
                        utilisateurCourant = null;
                        notifierEchec = true;
                    }
                }
            }
            if (aFermer != null) {
                aFermer.deconnecter();
            }
            if (notifierEchec) {
                CodeErreur codeEffectif = codeFinal;
                String messageEffectif = messageFinal;
                notifier(ecouteur -> ecouteur.onReconnexion(false));
                notifier(ecouteur -> ecouteur.onDeconnexion(codeEffectif, messageEffectif));
            }
        }
    }

    private boolean arretReconnexion(long generationAttendue) {
        return generation.get() != generationAttendue || ferme || deconnexionVolontaire || sessionRemplacee
                || !configuration.reconnexionAutomatique();
    }

    private static boolean dormir(long millisecondes) {
        try {
            Thread.sleep(millisecondes);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void traiterSessionRemplacee(Reponse reponse) {
        fermerAudioActif();
        fermerVideoActif();
        ClientReseau courant;
        synchronized (verrou) {
            generation.incrementAndGet();
            sessionRemplacee = true;
            deconnexionVolontaire = true;
            Thread reconnexion = threadReconnexion;
            if (reconnexion != null) {
                reconnexion.interrupt();
            }
            courant = reseau;
            reseau = null;
            etat = EtatConnexion.DECONNECTE;
            nomUtilisateur = null;
            nomComplet = null;
            motDePasse = null;
            utilisateurCourant = null;
        }
        arreterPings();
        if (courant != null) {
            courant.deconnecter();
        }
        String message = reponse.message() == null || reponse.message().isBlank()
                ? CodeErreur.SESSION_REMPLACEE.getLibelle()
                : reponse.message();
        echecsEnAttente(new ServiceClientException(CodeErreur.SESSION_REMPLACEE, message));
        notifier(ecouteur -> ecouteur.onDeconnexion(CodeErreur.SESSION_REMPLACEE, message));
    }

    private void demarrerPings() {
        synchronized (verrou) {
            arreterPingsInterne();
            if (etat != EtatConnexion.AUTHENTIFIE || ferme) {
                return;
            }
            ScheduledExecutorService planificateurLocal = Executors.newSingleThreadScheduledExecutor(tache -> {
                Thread thread = new Thread(tache, "client-reseau-ping");
                thread.setDaemon(true);
                return thread;
            });
            planificateur = planificateurLocal;
            planificateurLocal.scheduleWithFixedDelay(this::pingPeriodique, configuration.intervallePingMs(),
                    configuration.intervallePingMs(), TimeUnit.MILLISECONDS);
        }
    }

    private void arreterPings() {
        synchronized (verrou) {
            arreterPingsInterne();
        }
    }

    private void arreterPingsInterne() {
        ScheduledExecutorService planificateurLocal = planificateur;
        planificateur = null;
        if (planificateurLocal != null) {
            planificateurLocal.shutdownNow();
        }
    }

    private void pingPeriodique() {
        if (etat != EtatConnexion.AUTHENTIFIE) {
            return;
        }
        try {
            mesurerLatence();
        } catch (ServiceClientException e) {
            ClientReseau courant = reseau;
            if (courant != null && etat == EtatConnexion.AUTHENTIFIE) {
                LOG.debug("Ping periodique en echec : {}", e.getMessage());
                surPerteConnexion(courant, e);
            }
        }
    }

    private void verifierEtat(EtatConnexion attendu, String message) throws ServiceClientException {
        if (etat != attendu) {
            throw new ServiceClientException(CodeErreur.REQUETE_INVALIDE, message);
        }
    }

    private void verifierAuthentifie() throws ServiceClientException {
        if (etat != EtatConnexion.AUTHENTIFIE || !estAuthentifie()) {
            throw new ServiceClientException(CodeErreur.NON_AUTHENTIFIE, "Authentification requise");
        }
    }

    private void verifierConnecte() throws ServiceClientException {
        EtatConnexion courant = etat;
        if (courant != EtatConnexion.CONNECTE && courant != EtatConnexion.AUTHENTIFIE) {
            CodeErreur code = courant == EtatConnexion.RECONNEXION
                    ? CodeErreur.CONNEXION_PERDUE
                    : CodeErreur.CONNEXION_ECHOUEE;
            throw new ServiceClientException(code, "Le client n'est pas connecte");
        }
    }

    private long prochainId() {
        return compteurRequetes.incrementAndGet();
    }

    private void echecsEnAttente(ServiceClientException exception) {
        for (Long id : new ArrayList<>(enAttente.keySet())) {
            CompletableFuture<Reponse> future = enAttente.remove(id);
            if (future != null) {
                future.completeExceptionally(exception);
            }
        }
    }

    private static void verifierSucces(Reponse reponse) throws ServiceClientException {
        if (reponse == null || !reponse.succes()) {
            CodeErreur code = reponse == null || reponse.codeErreur() == null
                    ? CodeErreur.ERREUR_INTERNE
                    : reponse.codeErreur();
            String message = reponse == null || reponse.message() == null || reponse.message().isBlank()
                    ? code.getLibelle()
                    : reponse.message();
            throw new ServiceClientException(code, message);
        }
    }

    private void notifier(Consumer<ClientListener> action) {
        for (ClientListener ecouteur : ecouteurs) {
            try {
                action.accept(ecouteur);
            } catch (RuntimeException e) {
                LOG.warn("Erreur dans un ecouteur client : {}", e.getMessage());
            }
        }
    }

    private static String messageDe(Throwable cause) {
        if (cause == null) {
            return "cause inconnue";
        }
        return cause.getMessage() == null || cause.getMessage().isBlank()
                ? cause.getClass().getSimpleName()
                : cause.getMessage();
    }
}
