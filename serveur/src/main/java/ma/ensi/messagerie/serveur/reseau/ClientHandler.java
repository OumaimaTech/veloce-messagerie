package ma.ensi.messagerie.serveur.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.messagerie.persistance.ErreurPersistance;
import ma.ensi.messagerie.messagerie.service.ErreurMessagerie;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
import ma.ensi.messagerie.commun.protocole.FiltreDeserialisation;
import ma.ensi.messagerie.commun.protocole.Reponse;
import ma.ensi.messagerie.commun.protocole.Requete;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import ma.ensi.messagerie.serveur.persistance.ErreurStockage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLSocket;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

public class ClientHandler extends Thread {

    private static final Logger LOG = LoggerFactory.getLogger(ClientHandler.class);
    private static final long FENETRE_LIMITATION_NANOS = 1_000_000_000L;

    private final Serveur serveur;
    private final SSLSocket socket;
    private final ConfigurationServeur configuration;
    private final GestionnaireAuthentification authentification;
    private final GestionnaireSessions sessions;
    private final Object verrouEcriture = new Object();
    private final AtomicBoolean ferme = new AtomicBoolean(false);
    private final AtomicBoolean sessionRemplacee = new AtomicBoolean(false);
    private final String adresseDistante;

    private volatile ObjectInputStream entree;
    private volatile ObjectOutputStream sortie;
    private volatile UtilisateurConnecte utilisateur;
    private volatile Session session;
    private long debutFenetreNanos;
    private int requetesFenetre;

    ClientHandler(Serveur serveur, SSLSocket socket, ConfigurationServeur configuration,
                  GestionnaireAuthentification authentification, GestionnaireSessions sessions) {
        super("client-handler-" + socket.getPort());
        this.serveur = serveur;
        this.socket = socket;
        this.configuration = configuration;
        this.authentification = authentification;
        this.sessions = sessions;
        this.adresseDistante = socket.getInetAddress() == null
                ? "inconnue"
                : socket.getInetAddress().getHostAddress();
    }

    @Override
    public void run() {
        try {
            configurerSocket();
            sortie = new ObjectOutputStream(socket.getOutputStream());
            sortie.flush();
            entree = new ObjectInputStream(socket.getInputStream());
            entree.setObjectInputFilter(FiltreDeserialisation.creer(this::estAuthentifie));
            boucleLecture();
        } catch (SocketTimeoutException e) {
            LOG.info("Session expiree pour inactivite ({})", adresseDistante);
        } catch (EOFException | SocketException e) {
            LOG.debug("Connexion fermee par {} : {}", adresseDistante, e.getMessage());
        } catch (IOException | ClassNotFoundException e) {
            if (!ferme.get()) {
                LOG.warn("Erreur de communication avec {} : {}", adresseDistante, e.getMessage());
            }
        } catch (RuntimeException e) {
            LOG.error("Erreur inattendue dans le gestionnaire de {}", adresseDistante, e);
        } finally {
            fermer();
            serveur.deconnecterUtilisateur(this);
            serveur.retirerHandler(this);
        }
    }

    private void configurerSocket() throws IOException {
        socket.setUseClientMode(false);
        socket.setNeedClientAuth(false);
        socket.setEnabledProtocols(TlsSupport.protocolesAutorises(socket.getSupportedProtocols()));
        socket.setSoTimeout((int) Math.min(Integer.MAX_VALUE, configuration.delaiInactiviteMs()));
        socket.startHandshake();
    }

    private void boucleLecture() throws IOException, ClassNotFoundException {
        while (!ferme.get() && !sessionRemplacee.get()) {
            Object objet = entree.readObject();
            if (!(objet instanceof Requete requete)) {
                envoyerMessage(Reponse.erreur(0L, CodeErreur.REQUETE_INVALIDE, "Trame inconnue"));
                continue;
            }
            Session sessionCourante = session;
            if (sessionCourante != null) {
                sessions.toucher(sessionCourante.getId());
            }
            if (!autoriserRequete()) {
                envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TROP_DE_REQUETES));
                continue;
            }
            try {
                traiterMessage(requete);
            } catch (ErreurMessagerie e) {
                envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES, e.getMessage()));
            } catch (ErreurPersistance e) {
                LOG.error("Base de donnees indisponible", e);
                envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.ERREUR_INTERNE));
            }
        }
    }

    private boolean autoriserRequete() {
        long maintenant = System.nanoTime();
        if (maintenant - debutFenetreNanos >= FENETRE_LIMITATION_NANOS) {
            debutFenetreNanos = maintenant;
            requetesFenetre = 0;
        }
        requetesFenetre++;
        return requetesFenetre <= configuration.maxRequetesParSeconde();
    }

    public void traiterMessage(Requete requete) {
        if (requete == null) {
            return;
        }
        switch (requete.type()) {
            case PING -> envoyerMessage(Reponse.pong(requete.id(), System.currentTimeMillis()));
            case INSCRIPTION -> traiterInscription(requete);
            case CONNEXION -> traiterConnexion(requete);
            case CONNEXION_TELEPHONE -> traiterConnexionTelephone(requete);
            case DEMANDER_CODE_SMS -> traiterDemanderCodeSms(requete);
            case CONNEXION_SMS -> traiterConnexionSms(requete);
            case VERIFIER_TELEPHONE -> {
                if (!verifierAuthentification(requete)) {
                    return;
                }
                traiterVerifierTelephone(requete);
            }
            case DECONNEXION -> traiterDeconnexion(requete);
            case ENVOYER_MESSAGE -> {
                if (!verifierAuthentification(requete)) {
                    return;
                }
                traiterEnvoiMessage(requete);
            }
            case MARQUER_LU -> {
                if (!verifierAuthentification(requete)) {
                    return;
                }
                traiterMarquerLu(requete);
            }
            case SUPPRIMER_MESSAGE -> {
                if (!verifierAuthentification(requete)) {
                    return;
                }
                traiterSupprimerMessage(requete);
            }
            case MASQUER_MESSAGE, MARQUER_CONVERSATION_LUE, LISTE_CONVERSATIONS, HISTORIQUE -> {
                if (!verifierAuthentification(requete)) {
                    return;
                }
                traiterConversation(requete);
            }
            case COMMANDE -> {
                if (!verifierAuthentification(requete)) {
                    return;
                }
                traiterCommande(requete);
            }
            case LISTE_CONNECTES -> {
                if (!verifierAuthentification(requete)) {
                    return;
                }
                envoyerMessage(Reponse.succesListe(requete.id(), serveur.listeConnectes()));
            }
            case SIGNAL_APPEL -> {
                if (!verifierAuthentification(requete)) {
                    return;
                }
                traiterSignalAppel(requete);
            }
            case PREPARER_AUDIO, PREPARER_VIDEO -> {
                if (!verifierAuthentification(requete)) {
                    return;
                }
                traiterPreparerMedia(requete);
            }
        }
    }

    private boolean verifierAuthentification(Requete requete) {
        Session sessionCourante = session;
        if (sessionCourante == null || !utilisateurConnecte()) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.NON_AUTHENTIFIE));
            return false;
        }
        if (!sessions.estActive(sessionCourante.getId())) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.SESSION_EXPIREE));
            return false;
        }
        return true;
    }

    private boolean utilisateurConnecte() {
        return utilisateur != null && !ferme.get() && !sessionRemplacee.get();
    }

    private void traiterInscription(Requete requete) {
        if (session != null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DEJA_AUTHENTIFIE));
            return;
        }
        if (!requete.prenom().isBlank() || !requete.nom().isBlank()) {
            traiterCreationCompte(requete);
            return;
        }
        final String nomComplet;
        final String nomNormalise;
        try {
            nomComplet = ValidateurProtocole.validerNomComplet(requete.nomComplet());
            nomNormalise = ValidateurProtocole.normaliserNomUtilisateur(requete.nomUtilisateur());
            ValidateurProtocole.validerNomUtilisateur(nomNormalise);
            ValidateurProtocole.validerMotDePasse(requete.motDePasse());
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES, e.getMessage()));
            return;
        }
        String telephone = "";
        if (!requete.telephone().isBlank()) {
            try {
                telephone = ValidateurProtocole.normaliserTelephone(requete.telephone());
            } catch (IllegalArgumentException e) {
                envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TELEPHONE_INVALIDE, e.getMessage()));
                return;
            }
        }
        try {
            ResultatInscription resultat = authentification.inscrireAvecTelephone(nomComplet, nomNormalise,
                    requete.motDePasse(), telephone);
            if (resultat == ResultatInscription.NOM_EXISTANT) {
                envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.UTILISATEUR_EXISTANT));
                return;
            }
            if (resultat == ResultatInscription.TELEPHONE_EXISTANT) {
                envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TELEPHONE_EXISTANT));
                return;
            }
            LOG.info("Nouveau compte cree : {}", nomNormalise);
            envoyerMessage(Reponse.succes(requete.id(), telephone.isEmpty()
                    ? "Inscription reussie"
                    : "Inscription reussie, verifiez votre numero par SMS"));
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES, e.getMessage()));
        }
    }

    private void traiterCreationCompte(Requete requete) {
        try {
            ResultatInscription resultat = authentification.creerCompte(requete.prenom(), requete.nom(),
                    requete.motDePasse(), requete.telephone());
            switch (resultat) {
                case CREE -> {
                    LOG.info("Nouveau compte enregistre");
                    envoyerMessage(Reponse.succes(requete.id(), "Inscription reussie"));
                }
                case TELEPHONE_EXISTANT ->
                        envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TELEPHONE_EXISTANT));
                case NOM_EXISTANT -> envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.UTILISATEUR_EXISTANT));
            }
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES, e.getMessage()));
        } catch (ErreurStockage e) {
            LOG.error("Compte non enregistre", e);
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.ERREUR_INTERNE));
        }
    }

    private void traiterConnexion(Requete requete) {
        if (session != null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DEJA_AUTHENTIFIE));
            return;
        }
        Optional<UtilisateurAuthentifie> profil = authentification.authentifier(requete.nomUtilisateur(),
                requete.motDePasse());
        if (profil.isEmpty()) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.IDENTIFIANTS_INVALIDES));
            return;
        }
        finaliserConnexion(requete, profil.get());
    }

    private void traiterConnexionTelephone(Requete requete) {
        if (session != null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DEJA_AUTHENTIFIE));
            return;
        }
        Optional<UtilisateurAuthentifie> profil = authentification.authentifierParTelephone(requete.telephone(),
                requete.motDePasse());
        if (profil.isEmpty()) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.IDENTIFIANTS_INVALIDES));
            return;
        }
        finaliserConnexion(requete, profil.get());
    }

    private void finaliserConnexion(Requete requete, UtilisateurAuthentifie utilisateurAuthentifie) {
        UtilisateurConnecte courant = UtilisateurConnecte.enLigne(utilisateurAuthentifie.nomUtilisateur(),
                utilisateurAuthentifie.nomComplet(), System.currentTimeMillis(),
                utilisateurAuthentifie.numeroTelephone(), utilisateurAuthentifie.telephoneVerifie());
        this.utilisateur = courant;
        serveur.connecterUtilisateur(this, utilisateurAuthentifie);
        Session sessionCourante = session;
        Reponse reponse = Reponse.succesConnexion(requete.id(), courant, serveur.listeConnectes(),
                sessionCourante == null ? null : sessionCourante.getId());
        if (envoyerMessage(reponse)) {
            LOG.info("Utilisateur {} authentifie depuis {}", courant.nomUtilisateur(), adresseDistante);
            serveur.diffuserListeConnectes();
            serveur.livrerEnAttente(courant.nomUtilisateur());
        }
    }

    private void traiterDemanderCodeSms(Requete requete) {
        final String telephone;
        try {
            telephone = ValidateurProtocole.normaliserTelephone(requete.telephone());
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TELEPHONE_INVALIDE, e.getMessage()));
            return;
        }
        Session sessionCourante = session;
        if (sessionCourante != null) {
            Optional<String> telephoneCompte = authentification.telephoneDe(sessionCourante.getNomUtilisateur());
            if (telephoneCompte.isEmpty() || !telephoneCompte.get().equals(telephone)) {
                envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES,
                        "Ce numero n'est pas associe a votre compte"));
                return;
            }
        } else if (!authentification.existeTelephone(telephone)) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TELEPHONE_INTROUVABLE));
            return;
        }
        try {
            serveur.getCodesSms().demander(telephone, serveur.getServiceSms());
            envoyerMessage(Reponse.succes(requete.id(), "Code SMS envoye"));
        } catch (GestionnaireCodesSms.TropDeDemandesException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TROP_DE_CODES_SMS, e.getMessage()));
        } catch (SmsException e) {
            LOG.warn("Echec d'envoi SMS vers {} : {}", telephone, e.getMessage());
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.SMS_INDISPONIBLE));
        }
    }

    private void traiterConnexionSms(Requete requete) {
        if (session != null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DEJA_AUTHENTIFIE));
            return;
        }
        final String telephone;
        final String code;
        try {
            telephone = ValidateurProtocole.normaliserTelephone(requete.telephone());
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TELEPHONE_INVALIDE, e.getMessage()));
            return;
        }
        try {
            code = ValidateurProtocole.normaliserCodeSms(requete.codeSms());
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.CODE_SMS_INVALIDE, e.getMessage()));
            return;
        }
        if (authentification.trouverParTelephone(telephone).isEmpty()) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TELEPHONE_INTROUVABLE));
            return;
        }
        if (!serveur.getCodesSms().verifier(telephone, code)) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.CODE_SMS_INVALIDE));
            return;
        }
        Optional<UtilisateurAuthentifie> profil = authentification.marquerTelephoneVerifie(telephone);
        if (profil.isEmpty()) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TELEPHONE_INTROUVABLE));
            return;
        }
        finaliserConnexion(requete, profil.get());
    }

    private void traiterVerifierTelephone(Requete requete) {
        Session sessionCourante = session;
        if (sessionCourante == null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.NON_AUTHENTIFIE));
            return;
        }
        final String telephone;
        final String code;
        try {
            telephone = ValidateurProtocole.normaliserTelephone(requete.telephone());
            code = ValidateurProtocole.normaliserCodeSms(requete.codeSms());
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES, e.getMessage()));
            return;
        }
        Optional<String> telephoneCompte = authentification.telephoneDe(sessionCourante.getNomUtilisateur());
        if (telephoneCompte.isEmpty() || !telephoneCompte.get().equals(telephone)) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES,
                    "Ce numero n'est pas associe a votre compte"));
            return;
        }
        if (!serveur.getCodesSms().verifier(telephone, code)) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.CODE_SMS_INVALIDE));
            return;
        }
        Optional<UtilisateurAuthentifie> profil = authentification.marquerTelephoneVerifie(telephone);
        if (profil.isEmpty()) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.TELEPHONE_INTROUVABLE));
            return;
        }
        UtilisateurAuthentifie misAJour = profil.get();
        UtilisateurConnecte ancien = this.utilisateur;
        long connecteDepuis = ancien == null ? System.currentTimeMillis() : ancien.connecteDepuis();
        UtilisateurConnecte courant = UtilisateurConnecte.enLigne(misAJour.nomUtilisateur(), misAJour.nomComplet(),
                connecteDepuis, misAJour.numeroTelephone(), misAJour.telephoneVerifie());
        this.utilisateur = courant;
        if (envoyerMessage(Reponse.succesUtilisateur(requete.id(), courant, "Telephone verifie"))) {
            serveur.diffuserListeConnectes();
        }
    }

    private void traiterDeconnexion(Requete requete) {
        envoyerMessage(Reponse.succes(requete.id(), "Deconnexion reussie"));
        serveur.deconnecterUtilisateur(this);
        fermer();
    }

    private void traiterEnvoiMessage(Requete requete) {
        Session sessionCourante = session;
        if (sessionCourante == null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.NON_AUTHENTIFIE));
            return;
        }
        final String destinataire;
        try {
            destinataire = ValidateurProtocole.normaliserNomUtilisateur(requete.destinataire());
            ValidateurProtocole.validerNomUtilisateur(destinataire);
            if (destinataire.equals(sessionCourante.getNomUtilisateur())) {
                throw new IllegalArgumentException("Le destinataire doit etre different de l'expediteur");
            }
            ValidateurProtocole.validerContenu(requete.contenu());
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES, e.getMessage()));
            return;
        }
        if (!authentification.existe(destinataire)) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DESTINATAIRE_INTROUVABLE));
            return;
        }
        envoyerMessage(Reponse.succesMessage(requete.id(),
                serveur.envoyerMessagePrive(sessionCourante.getNomUtilisateur(), destinataire, requete.contenu())));
    }

    private void traiterMarquerLu(Requete requete) {
        Session sessionCourante = session;
        if (sessionCourante == null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.NON_AUTHENTIFIE));
            return;
        }
        if (requete.idMessage() <= 0) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES, "Identifiant de message invalide"));
            return;
        }
        if (!serveur.marquerLu(requete.idMessage(), sessionCourante.getNomUtilisateur())) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.MESSAGE_INTROUVABLE));
            return;
        }
        envoyerMessage(Reponse.succes(requete.id(), "Message marque comme lu"));
    }

    /** Seul l'expéditeur peut supprimer son message. Un message d'un autre donne la même erreur qu'un message inconnu. */
    private void traiterSupprimerMessage(Requete requete) {
        Session sessionCourante = session;
        if (sessionCourante == null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.NON_AUTHENTIFIE));
            return;
        }
        if (!serveur.supprimerPourTous(requete.idMessage(), sessionCourante.getNomUtilisateur())) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.MESSAGE_INTROUVABLE));
            return;
        }
        envoyerMessage(Reponse.succes(requete.id(), "Message supprime"));
    }

    /** Requêtes sur les discussions : la session donne le demandeur, qui ne voit donc que ses propres messages. */
    private void traiterConversation(Requete requete) {
        Session sessionCourante = session;
        if (sessionCourante == null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.NON_AUTHENTIFIE));
            return;
        }
        String moi = sessionCourante.getNomUtilisateur();
        String contact = ValidateurProtocole.normaliserNomUtilisateur(requete.destinataire());
        switch (requete.type()) {
            case LISTE_CONVERSATIONS ->
                    envoyerMessage(Reponse.succesConversations(requete.id(), serveur.conversationsDe(moi)));
            case HISTORIQUE -> envoyerMessage(Reponse.succesHistorique(requete.id(),
                    serveur.historique(moi, contact, Math.max(0L, requete.idMessage()))));
            case MARQUER_CONVERSATION_LUE -> {
                serveur.marquerConversationLue(moi, contact);
                envoyerMessage(Reponse.succes(requete.id(), "Conversation lue"));
            }
            case MASQUER_MESSAGE -> envoyerMessage(serveur.getMessagerie().supprimerPourMoi(requete.idMessage(), moi)
                    ? Reponse.succes(requete.id(), "Message supprime")
                    : Reponse.erreur(requete.id(), CodeErreur.MESSAGE_INTROUVABLE));
            default -> throw new IllegalArgumentException("Requete inattendue : " + requete.type());
        }
    }

    private void traiterCommande(Requete requete) {
        Session sessionCourante = session;
        if (sessionCourante == null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.NON_AUTHENTIFIE));
            return;
        }
        try {
            envoyerMessage(new TraitementCommandes(serveur)
                    .executer(requete.id(), sessionCourante.getNomUtilisateur(), requete.commande()));
        } catch (TraitementCommandes.CommandeRefusee e) {
            envoyerMessage(Reponse.erreur(requete.id(), e.code()));
        } catch (IllegalArgumentException | NullPointerException e) {
            // Champ absent ou mal formé : la faute vient du client, la connexion reste ouverte.
            LOG.debug("Commande invalide de {}", adresseDistante, e);
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.DONNEES_INVALIDES));
        }
    }

    private void traiterSignalAppel(Requete requete) {
        Session sessionCourante = session;
        if (sessionCourante == null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.NON_AUTHENTIFIE));
            return;
        }
        DonneesSignalAppel signal = requete.signal();
        if (signal == null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.SIGNAL_INVALIDE));
            return;
        }
        final DonneesSignalAppel effectif;
        try {
            String destinataire = ValidateurProtocole.normaliserNomUtilisateur(signal.destinataire());
            long horodatage = signal.horodatage() > 0 ? signal.horodatage() : System.currentTimeMillis();
            effectif = new DonneesSignalAppel(signal.appelId(), signal.type(), sessionCourante.getNomUtilisateur(),
                    destinataire, signal.video(), horodatage);
            ValidateurProtocole.validerSignal(effectif);
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.SIGNAL_INVALIDE, e.getMessage()));
            return;
        }
        boolean ouvrirVideo = effectif.video()
                && effectif.type() == ma.ensi.messagerie.commun.protocole.TypeSignalAppel.ACCEPTE;
        if (ouvrirVideo) {
            try {
                serveur.getVideo().creerOuObtenirAppel(effectif.appelId(), effectif.appelant(), effectif.destinataire());
            } catch (IllegalArgumentException e) {
                envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.SIGNAL_INVALIDE));
                return;
            }
        }
        if (!serveur.transmettreSignal(effectif)) {
            if (ouvrirVideo) serveur.getVideo().terminerAppel(effectif.appelId());
            CodeErreur code = authentification.existe(effectif.destinataire())
                    ? CodeErreur.DESTINATAIRE_HORS_LIGNE
                    : CodeErreur.DESTINATAIRE_INTROUVABLE;
            envoyerMessage(Reponse.erreur(requete.id(), code));
            return;
        }
        if (effectif.type() == ma.ensi.messagerie.commun.protocole.TypeSignalAppel.FIN
                || effectif.type() == ma.ensi.messagerie.commun.protocole.TypeSignalAppel.REFUSE) {
            serveur.getAudio().terminerAppel(effectif.appelId());
            serveur.getVideo().terminerAppel(effectif.appelId());
        }
        envoyerMessage(Reponse.succesSignal(requete.id()));
    }

    private void traiterPreparerMedia(Requete requete) {
        Session sessionCourante = session;
        if (sessionCourante == null) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.NON_AUTHENTIFIE));
            return;
        }
        final String destinataire;
        final String appelId = requete.contenu() == null ? "" : requete.contenu().trim();
        try {
            destinataire = ValidateurProtocole.normaliserNomUtilisateur(requete.destinataire());
            ValidateurProtocole.validerNomUtilisateur(destinataire);
            ValidateurProtocole.validerIdentifiantAppel(appelId);
            if (destinataire.equals(sessionCourante.getNomUtilisateur())) {
                throw new IllegalArgumentException("Le destinataire doit etre different de l'appelant");
            }
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.APPEL_AUDIO_INVALIDE, e.getMessage()));
            return;
        }
        ClientHandler cible = serveur.getClientsConnectes().get(destinataire);
        if (cible == null || !cible.estAuthentifie()) {
            CodeErreur code = authentification.existe(destinataire)
                    ? CodeErreur.DESTINATAIRE_HORS_LIGNE
                    : CodeErreur.DESTINATAIRE_INTROUVABLE;
            envoyerMessage(Reponse.erreur(requete.id(), code));
            return;
        }
        if (requete.type() == ma.ensi.messagerie.commun.protocole.TypeRequete.PREPARER_VIDEO) {
            String canal = serveur.getVideo().jetonPour(appelId, sessionCourante.getNomUtilisateur(), destinataire);
            envoyerMessage(canal == null ? Reponse.erreur(requete.id(), CodeErreur.SIGNAL_INVALIDE)
                    : Reponse.succesVideo(requete.id(), canal, serveur.getVideo().getPort()));
            return;
        }
        if (!serveur.getAudio().estDemarre()) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.AUDIO_INDISPONIBLE));
            return;
        }
        final String jeton;
        try {
            jeton = serveur.getAudio().creerOuObtenirAppel(appelId, sessionCourante.getNomUtilisateur(),
                    destinataire);
        } catch (IllegalArgumentException e) {
            envoyerMessage(Reponse.erreur(requete.id(), CodeErreur.APPEL_AUDIO_INVALIDE, e.getMessage()));
            return;
        }
        envoyerMessage(Reponse.succesAudio(requete.id(), jeton, serveur.getAudio().getPort()));
    }

    public boolean envoyerMessage(Reponse reponse) {
        if (reponse == null || ferme.get()) {
            return false;
        }
        synchronized (verrouEcriture) {
            ObjectOutputStream flux = sortie;
            if (ferme.get() || flux == null) {
                return false;
            }
            try {
                flux.reset();
                flux.writeObject(reponse);
                flux.flush();
                return true;
            } catch (IOException e) {
                LOG.debug("Echec d'envoi vers {} : {}", adresseDistante, e.getMessage());
                fermer();
                return false;
            }
        }
    }

    public void notifierSessionRemplacee() {
        if (sessionRemplacee.compareAndSet(false, true)) {
            envoyerMessage(Reponse.sessionRemplacee());
            fermer();
        }
    }

    public void fermer() {
        if (ferme.compareAndSet(false, true)) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    void definirSession(Session session) {
        this.session = session;
    }

    Session detacherSession() {
        Session sessionCourante = this.session;
        this.session = null;
        this.utilisateur = null;
        return sessionCourante;
    }

    public boolean estAuthentifie() {
        return utilisateurConnecte() && session != null;
    }

    public UtilisateurConnecte getUtilisateur() {
        return utilisateur;
    }

    public Session getSession() {
        return session;
    }

    public String getAdresseDistante() {
        return adresseDistante;
    }

    public boolean estFerme() {
        return ferme.get();
    }
}
