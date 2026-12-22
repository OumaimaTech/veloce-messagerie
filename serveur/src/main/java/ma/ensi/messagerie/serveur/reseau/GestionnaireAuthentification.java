package ma.ensi.messagerie.serveur.reseau;

import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import ma.ensi.messagerie.serveur.persistance.DepotComptes;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class GestionnaireAuthentification {

    private static final String ALGORITHME_DERIVATION = "PBKDF2WithHmacSHA256";
    private static final int TAILLE_SEL_OCTETS = 16;
    private static final int TAILLE_CLE_BITS = 256;
    private static final int TAILLE_CLE_OCTETS = TAILLE_CLE_BITS / 8;
    private static final byte[] SEL_FACTICE = new byte[TAILLE_SEL_OCTETS];

    private final ConcurrentHashMap<String, Compte> comptes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> telephoneVersNom = new ConcurrentHashMap<>();
    private final Object verrouInscription = new Object();
    private final SecureRandom aleatoire = new SecureRandom();
    private final int iterations;
    private final DepotComptes depot;

    public GestionnaireAuthentification() {
        this(ConfigurationServeur.ITERATIONS_PBKDF2_PAR_DEFAUT);
    }

    public GestionnaireAuthentification(int iterations) {
        this(iterations, DepotComptes.enMemoire());
    }

    public GestionnaireAuthentification(int iterations, DepotComptes depot) {
        if (iterations < ConfigurationServeur.ITERATIONS_PBKDF2_MIN) {
            throw new IllegalArgumentException("Le nombre d'iterations PBKDF2 doit etre au moins egal a 1000");
        }
        this.iterations = iterations;
        this.depot = depot;
        for (DepotComptes.CompteEnregistre c : depot.charger()) {
            memoriser(new Compte(c.nomUtilisateur(), c.prenom(), c.nom(), c.telephone(), c.telephoneVerifie(),
                    c.sel(), c.empreinte(), c.iterations()));
        }
    }

    public boolean inscrire(String nomComplet, String nomUtilisateur, String motDePasse) {
        return inscrireAvecTelephone(nomComplet, nomUtilisateur, motDePasse, null) == ResultatInscription.CREE;
    }

    public boolean inscrire(String nomComplet, String nomUtilisateur, String motDePasse, String telephone) {
        return inscrireAvecTelephone(nomComplet, nomUtilisateur, motDePasse, telephone) == ResultatInscription.CREE;
    }

    /** Inscription par prénom et nom : le nom d'utilisateur est construit ici (prenom.nom, prenom.nom2...). */
    public ResultatInscription creerCompte(String prenom, String nom, String motDePasse, String telephone) {
        String prenomValide = ValidateurProtocole.validerNomComplet(prenom);
        String nomValide = ValidateurProtocole.validerNomComplet(nom);
        ValidateurProtocole.validerNomComplet(prenomValide + " " + nomValide);
        ValidateurProtocole.validerMotDePasse(motDePasse);
        String telephoneNormalise = ValidateurProtocole.normaliserTelephone(telephone);
        return enregistrer(null, prenomValide, nomValide, motDePasse, telephoneNormalise);
    }

    public ResultatInscription inscrireAvecTelephone(String nomComplet, String nomUtilisateur, String motDePasse,
                                                      String telephone) {
        String nomCompletValide = ValidateurProtocole.validerNomComplet(nomComplet);
        String nomNormalise = ValidateurProtocole.normaliserNomUtilisateur(nomUtilisateur);
        ValidateurProtocole.validerNomUtilisateur(nomNormalise);
        ValidateurProtocole.validerMotDePasse(motDePasse);
        String telephoneNormalise = "";
        if (telephone != null && !telephone.isBlank()) {
            telephoneNormalise = ValidateurProtocole.normaliserTelephone(telephone);
        }
        return enregistrer(nomNormalise, "", nomCompletValide, motDePasse, telephoneNormalise);
    }

    private ResultatInscription enregistrer(String nomDemande, String prenom, String nom, String motDePasse,
                                            String telephoneNormalise) {
        byte[] sel = new byte[TAILLE_SEL_OCTETS];
        aleatoire.nextBytes(sel);
        byte[] empreinte = deriver(motDePasse.toCharArray(), sel, iterations);
        synchronized (verrouInscription) {
            String nomUtilisateur = nomDemande != null ? nomDemande : nomUtilisateurLibre(prenom, nom);
            if (comptes.containsKey(nomUtilisateur)) {
                return ResultatInscription.NOM_EXISTANT;
            }
            if (!telephoneNormalise.isEmpty() && telephoneVersNom.containsKey(telephoneNormalise)) {
                return ResultatInscription.TELEPHONE_EXISTANT;
            }
            depot.ajouter(new DepotComptes.CompteEnregistre(nomUtilisateur, prenom, nom, telephoneNormalise, false,
                    sel, empreinte, iterations));
            memoriser(new Compte(nomUtilisateur, prenom, nom, telephoneNormalise, false, sel, empreinte, iterations));
            return ResultatInscription.CREE;
        }
    }

    private void memoriser(Compte compte) {
        comptes.put(compte.nomUtilisateur(), compte);
        if (!compte.telephone().isEmpty()) {
            telephoneVersNom.put(compte.telephone(), compte.nomUtilisateur());
        }
    }

    /** 20 caractères au plus, la limite du module messagerie. */
    private String nomUtilisateurLibre(String prenom, String nom) {
        String p = lettresSimples(prenom);
        String n = lettresSimples(nom);
        String base = p.isEmpty() || n.isEmpty() ? p + n : p + "." + n;
        if (base.length() < ValidateurProtocole.LONGUEUR_MIN_NOM_UTILISATEUR) {
            base = "membre" + base;
        }
        base = base.substring(0, Math.min(base.length(), 16));
        String candidat = base;
        for (int i = 2; comptes.containsKey(candidat); i++) {
            candidat = base + i;
        }
        return candidat;
    }

    private static String lettresSimples(String texte) {
        return Normalizer.normalize(texte, Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    public Optional<UtilisateurAuthentifie> authentifier(String nomUtilisateur, String motDePasse) {
        final String nomNormalise;
        try {
            nomNormalise = ValidateurProtocole.normaliserNomUtilisateur(nomUtilisateur);
            ValidateurProtocole.validerNomUtilisateur(nomNormalise);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (!motDePasseAcceptable(motDePasse)) {
            return Optional.empty();
        }
        Compte compte = comptes.get(nomNormalise);
        return verifierMotDePasse(compte, motDePasse);
    }

    public Optional<UtilisateurAuthentifie> authentifierParTelephone(String telephone, String motDePasse) {
        final String telephoneNormalise;
        try {
            telephoneNormalise = ValidateurProtocole.normaliserTelephone(telephone);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (!motDePasseAcceptable(motDePasse)) {
            return Optional.empty();
        }
        String nom = telephoneVersNom.get(telephoneNormalise);
        Compte compte = nom == null ? null : comptes.get(nom);
        return verifierMotDePasse(compte, motDePasse);
    }

    public Optional<UtilisateurAuthentifie> trouverParTelephone(String telephone) {
        try {
            String nom = telephoneVersNom.get(ValidateurProtocole.normaliserTelephone(telephone));
            if (nom == null) {
                return Optional.empty();
            }
            Compte compte = comptes.get(nom);
            return compte == null ? Optional.empty() : Optional.of(compte.profil());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public Optional<UtilisateurAuthentifie> marquerTelephoneVerifie(String telephone) {
        final String telephoneNormalise;
        try {
            telephoneNormalise = ValidateurProtocole.normaliserTelephone(telephone);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        synchronized (verrouInscription) {
            String nom = telephoneVersNom.get(telephoneNormalise);
            if (nom == null) {
                return Optional.empty();
            }
            Compte compte = comptes.get(nom);
            if (compte == null) {
                return Optional.empty();
            }
            if (!compte.telephoneVerifie()) {
                depot.marquerTelephoneVerifie(nom);
                Compte misAJour = new Compte(compte.nomUtilisateur(), compte.prenom(), compte.nom(), compte.telephone(),
                        true, compte.sel(), compte.empreinte(), compte.iterations());
                comptes.put(nom, misAJour);
                compte = misAJour;
            }
            return Optional.of(compte.profil());
        }
    }

    public Optional<String> telephoneDe(String nomUtilisateur) {
        try {
            Compte compte = comptes.get(ValidateurProtocole.normaliserNomUtilisateur(nomUtilisateur));
            if (compte == null || compte.telephone().isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(compte.telephone());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public Optional<String> nomCompletDe(String nomUtilisateur) {
        Compte compte = comptes.get(nomUtilisateur);
        return compte == null ? Optional.empty() : Optional.of(compte.profil().nomComplet());
    }

    public boolean existe(String nomUtilisateur) {
        try {
            return comptes.containsKey(ValidateurProtocole.normaliserNomUtilisateur(nomUtilisateur));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public boolean existeTelephone(String telephone) {
        try {
            return telephoneVersNom.containsKey(ValidateurProtocole.normaliserTelephone(telephone));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public int nombreComptes() {
        return comptes.size();
    }

    private Optional<UtilisateurAuthentifie> verifierMotDePasse(Compte compte, String motDePasse) {
        if (compte == null) {
            deriver(motDePasse.toCharArray(), SEL_FACTICE, iterations);
            return Optional.empty();
        }
        byte[] candidat = deriver(motDePasse.toCharArray(), compte.sel(), compte.iterations());
        boolean valide = MessageDigest.isEqual(candidat, compte.empreinte());
        Arrays.fill(candidat, (byte) 0);
        if (!valide) {
            return Optional.empty();
        }
        return Optional.of(compte.profil());
    }

    private static boolean motDePasseAcceptable(String motDePasse) {
        return motDePasse != null && !motDePasse.isEmpty()
                && motDePasse.length() <= ValidateurProtocole.LONGUEUR_MAX_MOT_DE_PASSE;
    }

    private static byte[] deriver(char[] motDePasse, byte[] sel, int iterations) {
        PBEKeySpec specification = new PBEKeySpec(motDePasse, sel, iterations, TAILLE_CLE_BITS);
        try {
            SecretKeyFactory fabrique = SecretKeyFactory.getInstance(ALGORITHME_DERIVATION);
            byte[] resultat = fabrique.generateSecret(specification).getEncoded();
            if (resultat.length != TAILLE_CLE_OCTETS) {
                return Arrays.copyOf(resultat, TAILLE_CLE_OCTETS);
            }
            return resultat;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Derivation PBKDF2 indisponible", e);
        } finally {
            specification.clearPassword();
        }
    }

    private record Compte(
            String nomUtilisateur,
            String prenom,
            String nom,
            String telephone,
            boolean telephoneVerifie,
            byte[] sel,
            byte[] empreinte,
            int iterations
    ) {

        UtilisateurAuthentifie profil() {
            return new UtilisateurAuthentifie(nomUtilisateur, (prenom + " " + nom).strip(), telephone, telephoneVerifie);
        }
    }
}
