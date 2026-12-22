package ma.ensi.messagerie.serveur.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.Commande;
import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;
import ma.ensi.messagerie.commun.protocole.DonneesFichier;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.Reponse;
import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import ma.ensi.messagerie.messagerie.modele.Conversation;
import ma.ensi.messagerie.messagerie.modele.Message;
import ma.ensi.messagerie.messagerie.modele.PieceJointe;
import ma.ensi.messagerie.messagerie.persistance.ActionsDao;
import ma.ensi.messagerie.messagerie.persistance.ActionsDao.Reglages;
import ma.ensi.messagerie.messagerie.persistance.ActionsDao.Supplement;
import ma.ensi.messagerie.messagerie.service.ErreurMessagerie;
import ma.ensi.messagerie.messagerie.service.ServiceMessagerie;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Exécute les actions de la version 2. Le demandeur vient toujours de la session, jamais de la commande :
 * un client ne peut agir ni au nom d'un autre, ni sur un message qu'il n'a pas le droit de voir.
 */
final class TraitementCommandes {

    /** Refus que le client reconnaît par son code. */
    static final class CommandeRefusee extends ErreurMessagerie {
        private final CodeErreur code;

        CommandeRefusee(CodeErreur code) {
            super(code.getLibelle());
            this.code = code;
        }

        CodeErreur code() {
            return code;
        }
    }

    private static final int RESULTATS_MAX = 50;
    private static final int TRANSFERTS_MAX = 20;
    private static final int LONGUEUR_EMOJI_MAX = 16;

    private final Serveur serveur;
    private final ServiceMessagerie messagerie;
    private final ActionsDao actions;
    private final GestionnaireAuthentification comptes;

    TraitementCommandes(Serveur serveur) {
        this.serveur = serveur;
        this.messagerie = serveur.getMessagerie();
        this.actions = messagerie.actions();
        this.comptes = serveur.getAuthentification();
    }

    /** @throws ErreurMessagerie si l'action est refusée ; le message est destiné à l'utilisateur */
    Reponse executer(long id, String moi, Commande commande) {
        return switch (commande) {
            case Commande.Envoyer c -> Reponse.succesMessage(id, envoyer(moi, c));
            case Commande.Transferer c -> Reponse.succesHistorique(id, transferer(moi, c));
            case Commande.Reagir c -> {
                exigerVisible(c.idMessage(), moi);
                String emoji = c.emoji().strip();
                if (emoji.length() > LONGUEUR_EMOJI_MAX) {
                    throw new ErreurMessagerie("Reaction trop longue");
                }
                actions.reagir(c.idMessage(), moi, emoji);
                yield Reponse.succesMessage(id, serveur.diffuserModification(c.idMessage(), moi));
            }
            case Commande.Epingler c -> {
                exigerVisible(c.idMessage(), moi);
                actions.epingler(c.idMessage(), c.actif());
                yield Reponse.succesMessage(id, serveur.diffuserModification(c.idMessage(), moi));
            }
            case Commande.Etoiler c -> {
                Message m = exigerVisible(c.idMessage(), moi);
                actions.etoiler(c.idMessage(), moi, c.actif());
                yield Reponse.succesMessage(id, serveur.versDonnees(m, moi));
            }
            case Commande.MessagesEpingles c ->
                    Reponse.succesHistorique(id, messages(actions.epingles(Serveur.cleBase(moi, c.conversation()), moi), moi));
            case Commande.MessagesEtoiles c ->
                    Reponse.succesHistorique(id, messages(actions.etoiles(moi, RESULTATS_MAX), moi));
            case Commande.Rechercher c -> {
                String texte = c.texte().strip();
                yield Reponse.succesHistorique(id, texte.isEmpty() ? List.of()
                        : messages(actions.rechercher(moi, texte, RESULTATS_MAX), moi));
            }
            case Commande.Telecharger c -> {
                exigerVisible(c.idMessage(), moi);
                PieceJointe pj = messagerie.message(c.idMessage()).map(Message::getPieceJointe)
                        .orElseThrow(() -> new ErreurMessagerie("Ce message n'a pas de fichier"));
                yield Reponse.succesFichier(id, new DonneesFichier(pj.getNomFichier(), pj.getTypeMime(), pj.getDonnees()));
            }
            case Commande.CreerGroupe c -> creerGroupe(id, moi, c);
            case Commande.ModifierGroupe c -> modifierGroupe(id, moi, c);
            case Commande.Regler c -> {
                Conversation conv = exigerConversation(moi, c.conversation());
                Reglages r = actions.reglages(conv.getId(), moi);
                actions.regler(conv.getId(), moi, switch (c.reglage()) {
                    case ARCHIVEE -> new Reglages(c.actif(), r.nonLue());
                    case NON_LUE -> new Reglages(r.archivee(), c.actif());
                });
                yield Reponse.succes(id, "Reglage enregistre");
            }
            case Commande.ViderConversation c -> {
                Conversation conv = exigerConversation(moi, c.conversation());
                serveur.marquerConversationLue(moi, c.conversation());
                actions.masquerConversation(conv.getId(), moi);
                actions.regler(conv.getId(), moi, new Reglages(false, false));
                yield Reponse.succes(id, "Discussion videe");
            }
            case Commande.Repertoire c ->
                    Reponse.succesListe(id, actions.contacts(moi).stream().map(serveur::profil).toList());
            case Commande.AjouterContact c -> {
                String contact = trouverCompte(c.cle());
                if (contact.equals(moi)) {
                    throw new ErreurMessagerie("C'est ton propre compte");
                }
                serveur.enregistrerUtilisateur(moi);
                serveur.enregistrerUtilisateur(contact);
                actions.ajouterContact(moi, contact);
                yield Reponse.succesUtilisateur(id, serveur.profil(contact), "Contact ajoute");
            }
            case Commande.RetirerContact c -> {
                actions.retirerContact(moi, c.nomUtilisateur());
                yield Reponse.succes(id, "Contact retire");
            }
            case Commande.ChangerPhoto c -> {
                if (c.image().length > ConstantesProtocole.TAILLE_MAX_PHOTO_PROFIL) {
                    throw new ErreurMessagerie("Photo trop lourde");
                }
                serveur.enregistrerUtilisateur(moi);
                actions.definirPhoto(moi, c.image());
                serveur.diffuserListeConnectes();
                yield Reponse.succes(id, "Photo enregistree");
            }
            case Commande.Photo c ->
                    Reponse.succesFichier(id, new DonneesFichier("photo", "image/png", actions.photo(c.nomUtilisateur())));
        };
    }

    // ---- Messages ----

    private DonneesMessage envoyer(String moi, Commande.Envoyer c) {
        verifierDestination(moi, c.conversation());
        PieceJointe pj = null;
        if (c.fichier() != null) {
            try {
                pj = new PieceJointe(c.fichier().nom(), c.fichier().type(), c.fichier().contenu());
            } catch (IllegalArgumentException e) {
                throw new ErreurMessagerie(e.getMessage());
            }
        }
        String texte = c.texte();
        String contact = c.contact();
        if (!contact.isEmpty()) {
            texte = comptes.nomCompletDe(contact)
                    .orElseThrow(() -> new ErreurMessagerie("Ce contact n'existe pas"));
        }
        return serveur.envoyer(moi, c.conversation(), texte, pj, new Supplement(c.reponseA(), false, false, contact));
    }

    private List<DonneesMessage> transferer(String moi, Commande.Transferer c) {
        exigerVisible(c.idMessage(), moi);
        Set<String> cibles = new LinkedHashSet<>(c.conversations());
        if (cibles.isEmpty() || cibles.size() > TRANSFERTS_MAX) {
            throw new ErreurMessagerie("Choisis entre 1 et " + TRANSFERTS_MAX + " discussions");
        }
        cibles.forEach(cible -> verifierDestination(moi, cible));
        Message original = messagerie.message(c.idMessage()).orElseThrow();
        String contact = actions.supplement(c.idMessage()).contact();
        List<DonneesMessage> envoyes = new ArrayList<>();
        for (String cible : cibles) {
            envoyes.add(serveur.envoyer(moi, cible, original.getContenu(), original.getPieceJointe(),
                    new Supplement(0, true, false, contact)));
        }
        return envoyes;
    }

    private List<DonneesMessage> messages(List<Long> ids, String lecteur) {
        return ids.stream().map(messagerie::apercu).flatMap(Optional::stream)
                .map(m -> serveur.versDonnees(m, lecteur)).toList();
    }

    /** Un message inconnu et un message interdit donnent la même erreur. */
    private Message exigerVisible(long idMessage, String moi) {
        if (!actions.estVisible(idMessage, moi)) {
            throw new CommandeRefusee(CodeErreur.MESSAGE_INTROUVABLE);
        }
        return messagerie.apercu(idMessage).orElseThrow();
    }

    private void verifierDestination(String moi, String conversation) {
        if (conversation.startsWith(Commande.PREFIXE_GROUPE)) {
            exigerConversation(moi, conversation);
            return;
        }
        ValidateurProtocole.validerNomUtilisateur(conversation);
        if (conversation.equals(moi)) {
            throw new ErreurMessagerie("Impossible de s'ecrire a soi-meme");
        }
        if (!comptes.existe(conversation)) {
            throw new CommandeRefusee(CodeErreur.DESTINATAIRE_INTROUVABLE);
        }
    }

    private Conversation exigerConversation(String moi, String cle) {
        return messagerie.conversation(Serveur.cleBase(moi, cle)).filter(c -> c.estMembre(moi))
                .orElseThrow(() -> new ErreurMessagerie("Discussion introuvable"));
    }

    // ---- Groupes et contacts ----

    private Reponse creerGroupe(long id, String moi, Commande.CreerGroupe c) {
        Set<String> membres = new LinkedHashSet<>(c.membres());
        for (String membre : membres) {
            exigerCompte(membre);
        }
        serveur.enregistrerUtilisateur(moi);
        membres.forEach(serveur::enregistrerUtilisateur);
        Conversation groupe = messagerie.creerGroupe(moi, c.nom(), membres);
        serveur.diffuserConversation(groupe, moi);
        return Reponse.succesConversations(id, List.of(serveur.resume(groupe, moi)));
    }

    private Reponse modifierGroupe(long id, String moi, Commande.ModifierGroupe c) {
        String groupe = c.groupe();
        Conversation aJour = switch (c.action()) {
            case RENOMMER -> messagerie.renommerGroupe(groupe, moi, c.valeur());
            case AJOUTER -> {
                exigerCompte(c.valeur());
                serveur.enregistrerUtilisateur(c.valeur());
                yield messagerie.ajouterMembre(groupe, moi, c.valeur());
            }
            case RETIRER, QUITTER -> {
                String sortant = c.action() == Commande.ActionGroupe.QUITTER ? moi : c.valeur();
                Conversation reste = messagerie.retirerMembre(groupe, moi, sortant);
                if (!sortant.equals(moi)) {
                    serveur.envoyerA(sortant, Reponse.conversationSupprimee(groupe));
                }
                yield reste;
            }
            case SUPPRIMER -> {
                messagerie.supprimerGroupe(groupe, moi).stream().filter(m -> !m.equals(moi))
                        .forEach(m -> serveur.envoyerA(m, Reponse.conversationSupprimee(groupe)));
                yield null;
            }
        };
        if (aJour == null) {
            return Reponse.succesConversations(id, List.of());
        }
        serveur.diffuserConversation(aJour, moi);
        return Reponse.succesConversations(id, aJour.estMembre(moi) ? List.of(serveur.resume(aJour, moi)) : List.of());
    }

    private void exigerCompte(String nom) {
        if (!comptes.existe(nom)) {
            throw new ErreurMessagerie("Ce compte n'existe pas : " + nom);
        }
    }

    private String trouverCompte(String cle) {
        String propre = cle.strip();
        return comptes.trouverParTelephone(propre).map(UtilisateurAuthentifie::nomUtilisateur)
                .or(() -> Optional.of(ValidateurProtocole.normaliserNomUtilisateur(propre)).filter(comptes::existe))
                .orElseThrow(() -> new ErreurMessagerie("Aucun compte Veloce avec ce numero ou ce nom d'utilisateur"));
    }
}
