package ma.ensi.messagerie.commun.protocole;

public enum CodeErreur {
    REQUETE_INVALIDE("Requete invalide"),
    NON_AUTHENTIFIE("Authentification requise"),
    DEJA_AUTHENTIFIE("Session deja authentifiee"),
    IDENTIFIANTS_INVALIDES("Nom d'utilisateur ou mot de passe incorrect"),
    UTILISATEUR_EXISTANT("Ce nom d'utilisateur existe deja"),
    TELEPHONE_INVALIDE("Numero de telephone invalide"),
    TELEPHONE_EXISTANT("Ce numero de telephone est deja utilise"),
    TELEPHONE_INTROUVABLE("Aucun compte associe a ce numero de telephone"),
    CODE_SMS_INVALIDE("Code de verification SMS invalide ou expire"),
    TROP_DE_CODES_SMS("Trop de demandes de code SMS, reessayez plus tard"),
    SMS_INDISPONIBLE("Service SMS indisponible"),
    AUDIO_INDISPONIBLE("Peripherique audio indisponible"),
    APPEL_AUDIO_INVALIDE("Appel audio invalide ou indisponible"),
    VIDEO_INDISPONIBLE("Peripherique video indisponible"),
    APPEL_VIDEO_INVALIDE("Appel video invalide ou indisponible"),
    DONNEES_INVALIDES("Donnees invalides"),
    DESTINATAIRE_INVALIDE("Destinataire invalide"),
    DESTINATAIRE_INTROUVABLE("Destinataire introuvable"),
    DESTINATAIRE_HORS_LIGNE("Destinataire hors ligne"),
    MESSAGE_INTROUVABLE("Message introuvable"),
    SIGNAL_INVALIDE("Signal d'appel invalide"),
    CHARGE_MAXIMALE("Nombre maximal de connexions atteint"),
    TROP_DE_REQUETES("Trop de requetes, reessayez plus tard"),
    ERREUR_INTERNE("Erreur interne du serveur"),
    DELAI_DEPASSE("Delai de reponse depasse"),
    CONNEXION_ECHOUEE("Connexion au serveur impossible"),
    CONNEXION_PERDUE("Connexion au serveur perdue"),
    SESSION_REMPLACEE("Session remplacee par une nouvelle connexion"),
    SESSION_EXPIREE("Session expiree pour inactivite"),
    SERVICE_FERME("Service ferme");

    private final String libelle;

    CodeErreur(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
