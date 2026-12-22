package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.service.EtatConnexion;
import ma.ensi.messagerie.serveur.reseau.GestionnaireCodesSms;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import java.util.concurrent.TimeUnit;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosTelephone {

    private static final String TELEPHONE_LOCAL = "0612345678";
    private static final String TELEPHONE_E164 = "+212612345678";

    private ScenariosTelephone() {
    }

    static void executerTelephone() {
        titre("Numero de telephone et verification SMS");
        executerTel01();
        executerTel02();
        executerTel03();
        executerTel04();
        executerTel05();
        executerTel06();
    }

    private static Serveur demarrerAvecSms(SupportAudioTest.ServiceSmsCapture sms, GestionnaireCodesSms codes) {
        return ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide(), sms, codes);
    }

    private static GestionnaireCodesSms codesPermissifs() {
        return new GestionnaireCodesSms(300_000L, 0L, 5, 100, 900_000L);
    }

    private static void executerTel01() {
        executer("TEL-01", "Inscription avec numero normalise, unicite et validation du numero", () -> {
            SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
            Serveur serveur = demarrerAvecSms(sms, codesPermissifs());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = null;
            try {
                client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
                client.connecter("localhost", serveur.getPort());
                final ClientServiceImpl c = client;
                attendreErreur(CodeErreur.TELEPHONE_INVALIDE,
                        () -> c.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "12345"));
                attendreErreur(CodeErreur.TELEPHONE_INVALIDE,
                        () -> c.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "abc"));
                attendreErreur(CodeErreur.TELEPHONE_INVALIDE,
                        () -> c.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "06123456789"));
                egal(0, serveur.getAuthentification().nombreComptes(), "aucun compte cree avec numero invalide");
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "06 12-34.56.78");
                egal(1, serveur.getAuthentification().nombreComptes(), "compte cree");
                verifier(serveur.getAuthentification().existeTelephone("00212612345678"),
                        "numero stocke au format E.164");
                attendreErreur(CodeErreur.TELEPHONE_EXISTANT,
                        () -> c.inscrire("Autre Personne", "autre", "motdepasse2", "+212612345678"));
                attendreErreur(CodeErreur.UTILISATEUR_EXISTANT,
                        () -> c.inscrire("Autre Personne", "ahlam", "motdepasse2", "0699999999"));
                egal(1, serveur.getAuthentification().nombreComptes(), "toujours un seul compte");
                client.authentifierParTelephone("0612345678", "motdepasse1");
                egal(TELEPHONE_E164, client.numeroTelephoneCourant(), "numero courant normalise");
                verifier(!client.telephoneVerifie(), "telephone non verifie a l'inscription");
                ecouteur.attendreListe(liste -> liste.size() == 1
                        && TELEPHONE_E164.equals(liste.get(0).numeroTelephone())
                        && !liste.get(0).telephoneVerifie(), 3_000L);
                UtilisateurConnecte profil = ecouteur.derniersConnectes.get().get(0);
                egal("ahlam", profil.nomUtilisateur(), "nom utilisateur");
                egal(TELEPHONE_E164, profil.numeroTelephone(), "numero dans la liste des connectes");
                verifier(!profil.telephoneVerifie(), "indicateur verifie dans la liste");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerTel02() {
        executer("TEL-02", "Connexion par telephone et mot de passe, normalisation et erreurs", () -> {
            SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
            Serveur serveur = demarrerAvecSms(sms, codesPermissifs());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = null;
            try {
                client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "0612345678");
                final ClientServiceImpl c = client;
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> c.authentifierParTelephone("0612345678", "mauvaisMotDePasse"));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> c.authentifierParTelephone("0699999999", "motdepasse1"));
                attendreErreur(CodeErreur.TELEPHONE_INVALIDE,
                        () -> c.authentifierParTelephone("12345", "motdepasse1"));
                attendreErreur(CodeErreur.TELEPHONE_INVALIDE,
                        () -> c.authentifierParTelephone(null, "motdepasse1"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> c.authentifierParTelephone("0612345678", null));
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat inchange apres echecs");
                verifier(!client.estAuthentifie(), "non authentifie apres echecs");
                aucunEvenement(ecouteur.connexions, 150L, "aucun callback apres echecs");
                client.authentifierParTelephone("06 12 34 56 78", "motdepasse1");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "authentifie par telephone");
                egal("ahlam", client.nomUtilisateurCourant(), "nom utilisateur retrouve");
                egal("Ahlam El Idrissi", client.nomCompletCourant(), "nom complet retrouve");
                egal(TELEPHONE_E164, client.numeroTelephoneCourant(), "numero courant");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion par telephone"), "callback");
                ecouteur.attendreListe(liste -> liste.size() == 1, 3_000L);
                attendreErreur(CodeErreur.REQUETE_INVALIDE,
                        () -> c.authentifierParTelephone("0612345678", "motdepasse1"));
                client.deconnecter();
                client.connecter("localhost", serveur.getPort());
                client.authentifier("ahlam", "motdepasse1");
                egal(TELEPHONE_E164, client.numeroTelephoneCourant(), "numero courant apres connexion classique");
                verifier(client.mesurerLatence() >= 0L, "ping apres authentification");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerTel03() {
        executer("TEL-03", "Verification du telephone par code SMS en session authentifiee", () -> {
            SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
            Serveur serveur = demarrerAvecSms(sms, codesPermissifs());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = null;
            ClientServiceImpl autre = null;
            try {
                client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "0612345678");
                final ClientServiceImpl c = client;
                attendreErreur(CodeErreur.NON_AUTHENTIFIE,
                        () -> c.verifierTelephone("0612345678", "123456"));
                attendreErreur(CodeErreur.NON_AUTHENTIFIE,
                        () -> c.demarrerAppelAudio("karim", "appel-1"));
                client.authentifier("ahlam", "motdepasse1");
                recevoir(ecouteur.connexions, 2_000L, "onConnexion");
                ecouteur.attendreListe(liste -> liste.size() == 1 && !liste.get(0).telephoneVerifie(), 3_000L);
                client.demanderCodeSms("06 12 34 56 78");
                attendre(() -> sms.derniersCodes.containsKey(TELEPHONE_E164), 2_000L, "code SMS genere");
                egal(TELEPHONE_E164, recevoir(ecouteur.codesSmsEnvoyes, 2_000L, "onCodeSmsEnvoye"), "callback SMS");
                String code = sms.derniersCodes.get(TELEPHONE_E164);
                verifier(code.matches("[0-9]{6}"), "format du code");
                String faux = "000000".equals(code) ? "111111" : "000000";
                attendreErreur(CodeErreur.CODE_SMS_INVALIDE, () -> c.verifierTelephone("0612345678", faux));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> c.verifierTelephone("0699999999", code));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> c.verifierTelephone("0612345678", "12ab"));
                verifier(!client.telephoneVerifie(), "toujours non verifie apres erreurs");
                client.verifierTelephone("06 12 34 56 78", code);
                verifier(client.telephoneVerifie(), "telephone verifie");
                egal(TELEPHONE_E164, recevoir(ecouteur.telephonesVerifies, 2_000L, "onTelephoneVerifie"), "callback");
                ecouteur.attendreListe(liste -> liste.size() == 1 && liste.get(0).telephoneVerifie(), 3_000L);
                attendreErreur(CodeErreur.CODE_SMS_INVALIDE,
                        () -> c.verifierTelephone("0612345678", code));
                sms.envois.clear();
                client.demanderCodeSms("0612345678");
                SupportAudioTest.EnvoiSms renvoi = sms.envois.poll(2, TimeUnit.SECONDS);
                verifier(renvoi != null && !renvoi.code().equals(""), "nouveau code envoye");
                client.verifierTelephone("0612345678", renvoi.code());
                verifier(client.telephoneVerifie(), "toujours verifie apres nouveau code");
                client.deconnecter();
                autre = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                        ServeurTestSupport.configurationSansReconnexion());
                autre.connecter("localhost", serveur.getPort());
                autre.authentifier("ahlam", "motdepasse1");
                verifier(autre.telephoneVerifie(), "verification persistante pour une nouvelle session");
            } finally {
                nettoyer(serveur, client, autre);
            }
        });
    }

    private static void executerTel04() {
        executer("TEL-04", "Connexion sans mot de passe par code SMS sur une nouvelle session", () -> {
            SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
            Serveur serveur = demarrerAvecSms(sms, codesPermissifs());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = null;
            ClientServiceImpl mobile = null;
            try {
                client = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                        ServeurTestSupport.configurationSansReconnexion());
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "0612345678");
                client.demanderCodeSms("0612345678");
                String code = sms.attendreCode(TELEPHONE_E164, 2_000L);
                mobile = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
                final ClientServiceImpl m = mobile;
                attendreErreur(CodeErreur.NON_AUTHENTIFIE,
                        () -> m.verifierTelephone("0612345678", "123456"));
                mobile.connecter("localhost", serveur.getPort());
                String faux = "000000".equals(code) ? "111111" : "000000";
                attendreErreur(CodeErreur.CODE_SMS_INVALIDE, () -> m.authentifierParSms("0612345678", faux));
                attendreErreur(CodeErreur.CODE_SMS_INVALIDE, () -> m.authentifierParSms("0612345678", "abc"));
                attendreErreur(CodeErreur.TELEPHONE_INVALIDE, () -> m.authentifierParSms("123", code));
                attendreErreur(CodeErreur.TELEPHONE_INTROUVABLE, () -> m.authentifierParSms("0699999999", code));
                egal(EtatConnexion.CONNECTE, mobile.etatConnexion(), "toujours non authentifie apres echecs");
                aucunEvenement(ecouteur.connexions, 150L, "aucun callback apres echecs");
                sms.envois.clear();
                mobile.demanderCodeSms("06 12 34 56 78");
                SupportAudioTest.EnvoiSms envoi = sms.envois.poll(2, TimeUnit.SECONDS);
                verifier(envoi != null, "code SMS recu");
                egal(TELEPHONE_E164, recevoir(ecouteur.codesSmsEnvoyes, 2_000L, "onCodeSmsEnvoye"), "callback SMS");
                mobile.authentifierParSms("06 12 34 56 78", envoi.code());
                egal(EtatConnexion.AUTHENTIFIE, mobile.etatConnexion(), "authentifie par SMS");
                egal("ahlam", mobile.nomUtilisateurCourant(), "nom utilisateur");
                egal("Ahlam El Idrissi", mobile.nomCompletCourant(), "nom complet");
                egal(TELEPHONE_E164, mobile.numeroTelephoneCourant(), "numero courant");
                verifier(mobile.telephoneVerifie(), "telephone marque verifie");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion par SMS"), "callback");
                ecouteur.attendreListe(liste -> liste.size() == 1
                        && liste.get(0).telephoneVerifie(), 3_000L);
            } finally {
                nettoyer(serveur, client, mobile);
            }
        });
    }

    private static void executerTel05() {
        executer("TEL-05", "Limitation des demandes SMS, code expire et tentatives maximales", () -> {
            SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
            Serveur serveur = demarrerAvecSms(sms, new GestionnaireCodesSms());
            ClientServiceImpl client = null;
            try {
                client = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion());
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "0612345678");
                final ClientServiceImpl c = client;
                attendreErreur(CodeErreur.TELEPHONE_INTROUVABLE, () -> c.demanderCodeSms("0699999999"));
                attendreErreur(CodeErreur.TELEPHONE_INVALIDE, () -> c.demanderCodeSms("12345"));
                client.demanderCodeSms("0612345678");
                String code = sms.attendreCode(TELEPHONE_E164, 2_000L);
                attendreErreur(CodeErreur.TROP_DE_CODES_SMS, () -> c.demanderCodeSms("0612345678"));
                client.authentifierParSms("0612345678", code);
                verifier(client.estAuthentifie(), "authentifie avec le premier code");
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> c.demanderCodeSms("0699999999"));
            } finally {
                nettoyer(serveur, client);
            }
            SupportAudioTest.ServiceSmsCapture sms2 = new SupportAudioTest.ServiceSmsCapture();
            Serveur serveur2 = demarrerAvecSms(sms2,
                    new GestionnaireCodesSms(100L, 0L, 3, 10, 60_000L));
            ClientServiceImpl client2 = null;
            try {
                client2 = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion());
                client2.connecter("localhost", serveur2.getPort());
                client2.inscrire("Karim Bennani", "karim", "motdepasse2", "0612345678");
                final ClientServiceImpl c2 = client2;
                client2.demanderCodeSms("0612345678");
                String codeExpire = sms2.attendreCode(TELEPHONE_E164, 2_000L);
                Thread.sleep(160L);
                attendreErreur(CodeErreur.CODE_SMS_INVALIDE, () -> c2.authentifierParSms("0612345678", codeExpire));
                sms2.envois.clear();
                client2.demanderCodeSms("0612345678");
                SupportAudioTest.EnvoiSms envoi = sms2.envois.poll(2, TimeUnit.SECONDS);
                verifier(envoi != null, "second code recu");
                String code2 = envoi.code();
                String faux = "000000".equals(code2) ? "111111" : "000000";
                for (int i = 0; i < 3; i++) {
                    attendreErreur(CodeErreur.CODE_SMS_INVALIDE, () -> c2.authentifierParSms("0612345678", faux));
                }
                attendreErreur(CodeErreur.CODE_SMS_INVALIDE, () -> c2.authentifierParSms("0612345678", code2));
            } finally {
                nettoyer(serveur2, client2);
            }
        });
    }

    private static void executerTel06() {
        executer("TEL-06", "Service SMS indisponible : erreur SMS_INDISPONIBLE sans code actif", () -> {
            SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
            sms.echec.set(true);
            Serveur serveur = demarrerAvecSms(sms, codesPermissifs());
            ClientServiceImpl client = null;
            try {
                client = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion());
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "0612345678");
                final ClientServiceImpl c = client;
                attendreErreur(CodeErreur.SMS_INDISPONIBLE, () -> c.demanderCodeSms("0612345678"));
                egal(0, serveur.getCodesSms().nombreCodesActifs(), "aucun code actif apres echec");
                attendreErreur(CodeErreur.CODE_SMS_INVALIDE, () -> c.authentifierParSms("0612345678", "123456"));
                sms.echec.set(false);
                client.demanderCodeSms("0612345678");
                String code = sms.attendreCode(TELEPHONE_E164, 2_000L);
                client.authentifierParSms("0612345678", code);
                verifier(client.estAuthentifie() && client.telephoneVerifie(), "connexion SMS apres retablissement");
                egal(0, serveur.getCodesSms().nombreCodesActifs(), "code consomme apres verification");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }
}
