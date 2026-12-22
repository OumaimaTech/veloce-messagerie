package ma.ensi.messagerie.commun.service;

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

    void envoyerMessage(String destinataire, String contenu) throws ServiceClientException;

    void marquerCommeLu(long idMessage) throws ServiceClientException;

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
