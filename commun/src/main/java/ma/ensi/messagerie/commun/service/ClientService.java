package ma.ensi.messagerie.commun.service;

import ma.ensi.messagerie.commun.protocole.Commande;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.Reponse;
import ma.ensi.messagerie.commun.protocole.ResumeConversation;
import java.util.List;
import ma.ensi.messagerie.commun.media.CanalMedia;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;

public interface ClientService extends AutoCloseable {

    void connecter(String adresse, int port) throws ServiceClientException;

    void inscrire(String nomComplet, String nomUtilisateur, String motDePasse) throws ServiceClientException;

    void inscrire(String nomComplet, String nomUtilisateur, String motDePasse, String telephone)
            throws ServiceClientException;

    /** Inscription par prénom et nom ; la connexion se fait ensuite avec le téléphone. */
    void creerCompte(String prenom, String nom, String motDePasse, String telephone) throws ServiceClientException;

    void authentifier(String nomUtilisateur, String motDePasse) throws ServiceClientException;

    void authentifierParTelephone(String telephone, String motDePasse) throws ServiceClientException;

    void demanderCodeSms(String telephone) throws ServiceClientException;

    void authentifierParSms(String telephone, String codeSms) throws ServiceClientException;

    void verifierTelephone(String telephone, String codeSms) throws ServiceClientException;

    void deconnecter();

    boolean estConnecte();

    boolean estAuthentifie();

    String nomUtilisateurCourant();

    String nomCompletCourant();

    String numeroTelephoneCourant();

    boolean telephoneVerifie();

    EtatConnexion etatConnexion();

    /**
     * Le serveur enregistre le message, puis le transmet tout de suite ou à la prochaine connexion du destinataire.
     *
     * @return le message enregistré, avec son identifiant et son statut (ENVOYE si le destinataire est hors ligne)
     */
    DonneesMessage envoyerMessage(String destinataire, String contenu) throws ServiceClientException;

    void marquerCommeLu(long idMessage) throws ServiceClientException;

    /** Supprime un de ses messages pour les deux participants. */
    void supprimerMessage(long idMessage) throws ServiceClientException;

    /** Supprime un message pour soi seulement. */
    void masquerMessage(long idMessage) throws ServiceClientException;

    void marquerConversationLue(String contact) throws ServiceClientException;

    /** Discussions déjà commencées, la plus récente en premier. */
    List<ResumeConversation> conversations() throws ServiceClientException;

    /** Messages d'une discussion, du plus ancien au plus récent ; avantId = 0 pour les derniers. */
    List<DonneesMessage> historique(String contact, long avantId) throws ServiceClientException;

    /** Exécute une action de la version 2 ; le champ utile de la réponse dépend de la commande. */
    Reponse commander(Commande commande) throws ServiceClientException;

    void demanderListeConnectes() throws ServiceClientException;

    void envoyerSignalAppel(String destinataire, String appelId, TypeSignalAppel type, boolean video)
            throws ServiceClientException;

    SessionAudio demarrerAppelAudio(String destinataire, String appelId) throws ServiceClientException;

    SessionAudio appelAudioActif();

    void couperMicrophone(boolean coupe);

    boolean microphoneCoupe();

    void arreterAppelAudio();

    SessionVideo demarrerAppelVideo(String destinataire, String appelId) throws ServiceClientException;

    CanalMedia preparerCanalVideo(String destinataire, String appelId) throws ServiceClientException;

    SessionVideo appelVideoActif();

    void arreterAppelVideo();

    long mesurerLatence() throws ServiceClientException;

    long derniereLatenceMs();

    void ajouterEcouteur(ClientListener ecouteur);

    void retirerEcouteur(ClientListener ecouteur);

    @Override
    void close();
}
