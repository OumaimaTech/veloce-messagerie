package ma.ensi.messagerie.messagerie.service;

import ma.ensi.messagerie.messagerie.modele.Conversation;
import ma.ensi.messagerie.messagerie.modele.Message;
import ma.ensi.messagerie.messagerie.modele.PieceJointe;
import ma.ensi.messagerie.messagerie.modele.StatutMessage;
import ma.ensi.messagerie.messagerie.modele.Utilisateur;
import ma.ensi.messagerie.messagerie.persistance.ActionsDao;
import ma.ensi.messagerie.messagerie.persistance.ConnectionBDD;
import ma.ensi.messagerie.messagerie.persistance.ConversationDaoImpl;
import ma.ensi.messagerie.messagerie.persistance.IDAOConversation;
import ma.ensi.messagerie.messagerie.persistance.IDAOMessage;
import ma.ensi.messagerie.messagerie.persistance.IDAOUtilisateur;
import ma.ensi.messagerie.messagerie.persistance.MessageDaoImpl;
import ma.ensi.messagerie.messagerie.persistance.UtilisateurDaoImpl;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Point d'entree de la partie 02 "Messagerie et donnees".
 * <p>
 * Utilise cote serveur (partie 01 Reseau) : le ClientHandler appelle ces methodes, puis
 * transmet les messages aux destinataires connectes. Toutes les methodes sont sures en
 * multithread (les acces a la base sont serialises par {@link ConnectionBDD}).
 *
 * <h2>Scenario d'un message prive (V1)</h2>
 * <ol>
 *   <li>Alice envoie "Salut" a Bob : {@link #envoyerMessagePrive} -> enregistre, statut ENVOYE.
 *       Le serveur confirme a Alice (une coche) et transmet a Bob s'il est connecte.</li>
 *   <li>Le client de Bob recoit le message : {@link #marquerLivre} -> LIVRE (deux coches pour Alice).</li>
 *   <li>Bob ouvre la conversation : {@link #marquerConversationLue} -> LU.</li>
 *   <li>Si Bob etait hors ligne, a sa connexion le serveur appelle {@link #messagesEnAttente}.</li>
 * </ol>
 */
public class ServiceMessagerie {

    /** Nombre de messages charges par defaut quand on ouvre une conversation. */
    public static final int TAILLE_PAGE = 50;

    private final ConnectionBDD base;
    private final IDAOUtilisateur utilisateurs;
    private final IDAOConversation conversations;
    private final IDAOMessage messages;
    private final ActionsDao actions;

    public ServiceMessagerie(ConnectionBDD base) {
        this.base = base;
        this.utilisateurs = new UtilisateurDaoImpl(base);
        this.conversations = new ConversationDaoImpl(base);
        this.messages = new MessageDaoImpl(base);
        this.actions = new ActionsDao(base);
    }

    /** Reactions, etoiles, epingles, reglages, repertoire et photos. */
    public ActionsDao actions() {
        return actions;
    }

    // ------------------------------------------------------------------ utilisateurs

    /**
     * Appele a la connexion d'un client : cree l'utilisateur s'il n'existe pas encore,
     * sinon renvoie celui de la base. (L'authentification par mot de passe est geree par
     * la partie Reseau.)
     */
    public Utilisateur inscrireOuRetrouver(String pseudo, String nomAffiche) {
        verifierPseudo(pseudo);
        return base.executer(c -> {
            utilisateurs.ajouter(new Utilisateur(pseudo, nomAffiche));
            return utilisateurs.getById(pseudo).orElseThrow();
        });
    }

    public Optional<Utilisateur> utilisateur(String pseudo) {
        return utilisateurs.getById(pseudo);
    }

    public List<Utilisateur> tousLesUtilisateurs() {
        return utilisateurs.findAll();
    }

    public void modifierNomAffiche(String pseudo, String nomAffiche) {
        exigerUtilisateur(pseudo);
        // passe par le modele pour la validation
        Utilisateur u = utilisateurs.getById(pseudo).orElseThrow();
        u.setNomAffiche(nomAffiche);
        utilisateurs.modifierNomAffiche(pseudo, u.getNomAffiche());
    }

    // ------------------------------------------------------------------ messages prives (V1)

    /** Enregistre un message prive ; la conversation est creee au premier message. */
    public Envoi envoyerMessagePrive(String expediteur, String destinataire, String contenu) {
        return envoyerPrive(expediteur, destinataire, contenu, null);
    }

    /** Message prive avec un fichier (texte facultatif). */
    public Envoi envoyerFichierPrive(String expediteur, String destinataire, String legende, PieceJointe pj) {
        if (pj == null) {
            throw new ErreurMessagerie("Aucun fichier a envoyer");
        }
        return envoyerPrive(expediteur, destinataire, legende, pj);
    }

    private Envoi envoyerPrive(String expediteur, String destinataire, String contenu, PieceJointe pj) {
        if (expediteur.equals(destinataire)) {
            throw new ErreurMessagerie("Impossible de s'envoyer un message a soi-meme");
        }
        return base.executer(c -> {
            exigerUtilisateur(expediteur);
            exigerUtilisateur(destinataire);
            Conversation conv = conversationPrivee(expediteur, destinataire);
            return enregistrer(conv, expediteur, contenu, pj);
        });
    }

    /** Renvoie la conversation privee entre a et b, en la creant si besoin. */
    public Conversation conversationPrivee(String a, String b) {
        return base.executer(c -> {
            exigerUtilisateur(a);
            exigerUtilisateur(b);
            String id = Conversation.idPrivee(a, b);
            return conversations.getById(id).orElseGet(() -> {
                Conversation nouvelle = Conversation.privee(a, b);
                conversations.ajouter(nouvelle);
                return nouvelle;
            });
        });
    }

    /** Historique prive entre deux utilisateurs (les {@value #TAILLE_PAGE} derniers messages). */
    public List<Message> historiquePrive(String a, String b) {
        String id = Conversation.idPrivee(a, b);
        if (conversations.getById(id).isEmpty()) {
            return List.of();
        }
        return messages.historique(id, a, TAILLE_PAGE, 0);
    }

    // ------------------------------------------------------------------ groupes (V2)

    /** Cree un groupe ; le createur en devient l'administrateur. */
    public Conversation creerGroupe(String createur, String nom, Set<String> membres) {
        return base.executer(c -> {
            exigerUtilisateur(createur);
            Set<String> tous = new LinkedHashSet<>(membres);
            tous.remove(createur);
            if (tous.isEmpty()) {
                throw new ErreurMessagerie("Un groupe doit avoir au moins un autre membre que son createur");
            }
            for (String m : tous) {
                exigerUtilisateur(m);
            }
            Conversation groupe;
            try {
                groupe = Conversation.groupe(nom, createur, tous);
            } catch (IllegalArgumentException e) {
                throw new ErreurMessagerie(e.getMessage());
            }
            conversations.ajouter(groupe);
            return conversations.getById(groupe.getId()).orElseThrow();
        });
    }

    /** Seul l'administrateur peut ajouter un membre. Renvoie le groupe a jour. */
    public Conversation ajouterMembre(String groupeId, String demandeur, String nouveau) {
        return base.executer(c -> {
            Conversation g = exigerGroupe(groupeId);
            exigerAdministrateur(g, demandeur);
            exigerUtilisateur(nouveau);
            if (!conversations.ajouterMembre(groupeId, nouveau)) {
                throw new ErreurMessagerie(nouveau + " est deja membre du groupe");
            }
            return conversations.getById(groupeId).orElseThrow();
        });
    }

    /**
     * L'administrateur retire un membre, ou un membre se retire lui-meme (quitter le groupe).
     * L'administrateur ne peut pas quitter son groupe : il doit le supprimer.
     */
    public Conversation retirerMembre(String groupeId, String demandeur, String membre) {
        return base.executer(c -> {
            Conversation g = exigerGroupe(groupeId);
            boolean quitte = demandeur.equals(membre);
            if (!quitte) {
                exigerAdministrateur(g, demandeur);
            }
            if (g.estAdministrateur(membre)) {
                throw new ErreurMessagerie("L'administrateur ne peut pas quitter le groupe : il doit le supprimer");
            }
            if (!conversations.retirerMembre(groupeId, membre)) {
                throw new ErreurMessagerie(membre + " n'est pas membre du groupe");
            }
            messages.oublierReceptions(groupeId, membre);
            return conversations.getById(groupeId).orElseThrow();
        });
    }

    public Conversation quitterGroupe(String groupeId, String membre) {
        return retirerMembre(groupeId, membre, membre);
    }

    public Conversation renommerGroupe(String groupeId, String demandeur, String nouveauNom) {
        return base.executer(c -> {
            Conversation g = exigerGroupe(groupeId);
            exigerAdministrateur(g, demandeur);
            String nom;
            try {
                nom = Conversation.verifierNom(nouveauNom);
            } catch (IllegalArgumentException e) {
                throw new ErreurMessagerie(e.getMessage());
            }
            conversations.renommer(groupeId, nom);
            return conversations.getById(groupeId).orElseThrow();
        });
    }

    /** Supprime le groupe et tout son historique (administrateur seulement). Renvoie les anciens membres. */
    public Set<String> supprimerGroupe(String groupeId, String demandeur) {
        return base.executer(c -> {
            Conversation g = exigerGroupe(groupeId);
            exigerAdministrateur(g, demandeur);
            conversations.supprimer(groupeId);
            return g.getMembres();
        });
    }

    public Envoi envoyerMessageGroupe(String expediteur, String groupeId, String contenu) {
        return envoyerDansGroupe(expediteur, groupeId, contenu, null);
    }

    public Envoi envoyerFichierGroupe(String expediteur, String groupeId, String legende, PieceJointe pj) {
        if (pj == null) {
            throw new ErreurMessagerie("Aucun fichier a envoyer");
        }
        return envoyerDansGroupe(expediteur, groupeId, legende, pj);
    }

    private Envoi envoyerDansGroupe(String expediteur, String groupeId, String contenu, PieceJointe pj) {
        return base.executer(c -> {
            Conversation g = exigerGroupe(groupeId);
            exigerMembre(g, expediteur);
            return enregistrer(g, expediteur, contenu, pj);
        });
    }

    public Set<String> membres(String conversationId) {
        return exigerConversation(conversationId).getMembres();
    }

    // ------------------------------------------------------------------ commun prive / groupe

    /** Toutes les conversations (privees et groupes) d'un utilisateur, la plus active en premier. */
    public List<Conversation> conversationsDe(String pseudo) {
        return conversations.conversationsDe(pseudo);
    }

    public Optional<Conversation> conversation(String conversationId) {
        return conversations.getById(conversationId);
    }

    /** Les {@value #TAILLE_PAGE} derniers messages d'une conversation dont le demandeur est membre. */
    public List<Message> historique(String conversationId, String demandeur) {
        return historique(conversationId, demandeur, TAILLE_PAGE, 0);
    }

    /**
     * Historique pagine : {@code avantId} = id du plus ancien message deja affiche
     * (0 pour la derniere page). Renvoie au plus {@code limite} messages, du plus ancien au plus recent.
     */
    public List<Message> historique(String conversationId, String demandeur, int limite, long avantId) {
        if (limite <= 0) {
            throw new ErreurMessagerie("La limite doit etre positive");
        }
        return base.executer(c -> {
            exigerMembre(exigerConversation(conversationId), demandeur);
            return messages.historique(conversationId, demandeur, limite, avantId);
        });
    }

    /** Messages recus pendant que l'utilisateur etait hors ligne (a envoyer a sa connexion). */
    public List<Message> messagesEnAttente(String pseudo) {
        return messages.enAttente(pseudo);
    }

    /**
     * Le client du destinataire a bien recu le message.
     *
     * @return le message avec son statut global a jour (pour prevenir l'expediteur), ou vide
     *         si rien n'a change (deja livre, ou pas destinataire)
     */
    public Optional<Message> marquerLivre(long messageId, String destinataire) {
        return avancer(messageId, destinataire, StatutMessage.LIVRE);
    }

    /** Le destinataire a lu le message. Meme valeur de retour que {@link #marquerLivre}. */
    public Optional<Message> marquerLu(long messageId, String destinataire) {
        return avancer(messageId, destinataire, StatutMessage.LU);
    }

    /**
     * Le lecteur a ouvert la conversation : tous les messages des autres deviennent LU pour lui.
     *
     * @return les messages dont le statut a change (pour prevenir leurs expediteurs)
     */
    public List<Message> marquerConversationLue(String conversationId, String lecteur) {
        return base.executer(c -> {
            exigerMembre(exigerConversation(conversationId), lecteur);
            List<Message> changes = new ArrayList<>();
            for (long id : messages.nonLus(conversationId, lecteur)) {
                if (messages.avancerReception(id, lecteur, StatutMessage.LU)) {
                    changes.add(messages.apercu(id).orElseThrow());
                }
            }
            return changes;
        });
    }

    /** Nombre de messages non lus dans une conversation (la pastille verte de l'interface). */
    public int nombreNonLus(String conversationId, String pseudo) {
        return messages.nonLus(conversationId, pseudo).size();
    }

    /** Statut d'un message pour un destinataire precis (utile pour "Lu par..." dans un groupe). */
    public Optional<StatutMessage> statutPour(long messageId, String destinataire) {
        return messages.statutPour(messageId, destinataire);
    }

    /** Sans le contenu de la piece jointe : a preferer pour afficher ou transmettre un message. */
    public Optional<Message> apercu(long messageId) {
        return messages.apercu(messageId);
    }

    /**
     * Enregistre un message dans une discussion a deux ou un groupe.
     *
     * @param pj         piece jointe, ou null
     * @param supplement reponse, transfert ou contact partage
     */
    public Message envoyer(String expediteur, String conversationId, String contenu, PieceJointe pj,
                           ActionsDao.Supplement supplement) {
        return base.executer(c -> {
            Conversation conv = exigerConversation(conversationId);
            exigerMembre(conv, expediteur);
            if (supplement.reponseA() != 0) {
                boolean memeDiscussion = messages.apercu(supplement.reponseA())
                        .filter(m -> m.getConversationId().equals(conversationId)).isPresent();
                if (!memeDiscussion) {
                    throw new ErreurMessagerie("Le message cite n'est pas dans cette discussion");
                }
            }
            long id = enregistrer(conv, expediteur, contenu, pj).message().getId();
            actions.completer(id, supplement);
            return messages.apercu(id).orElseThrow();
        });
    }

    public Optional<Message> message(long messageId) {
        return messages.getById(messageId);
    }

    /**
     * « Supprimer pour tout le monde » : reserve a l'expediteur.
     *
     * @return le message supprime, ou vide s'il est inconnu, deja supprime ou ecrit par quelqu'un d'autre
     */
    public Optional<Message> supprimerPourTous(long messageId, String demandeur) {
        return base.executer(c -> {
            Optional<Message> m = messages.getById(messageId);
            if (m.isEmpty() || !m.get().getExpediteur().equals(demandeur) || !messages.supprimer(messageId)) {
                return Optional.empty();
            }
            return messages.getById(messageId);
        });
    }

    /** « Supprimer pour moi ». Faux si le message est inconnu ou si le demandeur n'est pas membre. */
    public boolean supprimerPourMoi(long messageId, String demandeur) {
        return base.executer(c -> {
            Optional<Message> m = messages.getById(messageId);
            if (m.isEmpty() || !exigerConversation(m.get().getConversationId()).estMembre(demandeur)) {
                return false;
            }
            messages.masquer(messageId, demandeur);
            return true;
        });
    }

    // ------------------------------------------------------------------ outils internes

    private Optional<Message> avancer(long messageId, String destinataire, StatutMessage statut) {
        return base.executer(c -> {
            if (!messages.avancerReception(messageId, destinataire, statut)) {
                return Optional.empty();
            }
            return messages.apercu(messageId);
        });
    }

    private Envoi enregistrer(Conversation conv, String expediteur, String contenu, PieceJointe pj) {
        Message m;
        try {
            m = Message.nouveau(conv.getId(), expediteur, contenu, pj);
        } catch (IllegalArgumentException e) {
            throw new ErreurMessagerie(e.getMessage());
        }
        List<String> destinataires = conv.getMembres().stream().filter(p -> !p.equals(expediteur)).toList();
        messages.ajouter(m, destinataires);
        return new Envoi(m, destinataires);
    }

    private static void verifierPseudo(String pseudo) {
        try {
            Utilisateur.verifierPseudo(pseudo);
        } catch (IllegalArgumentException e) {
            throw new ErreurMessagerie(e.getMessage());
        }
    }

    private void exigerUtilisateur(String pseudo) {
        if (pseudo == null || !utilisateurs.existe(pseudo)) {
            throw new ErreurMessagerie("Utilisateur inconnu : " + pseudo);
        }
    }

    private Conversation exigerConversation(String id) {
        return conversations.getById(id).orElseThrow(() -> new ErreurMessagerie("Conversation inconnue : " + id));
    }

    private Conversation exigerGroupe(String id) {
        Conversation c = exigerConversation(id);
        if (!c.estGroupe()) {
            throw new ErreurMessagerie("Cette conversation n'est pas un groupe");
        }
        return c;
    }

    private static void exigerMembre(Conversation c, String pseudo) {
        if (!c.estMembre(pseudo)) {
            throw new ErreurMessagerie(pseudo + " n'est pas membre de cette conversation");
        }
    }

    private static void exigerAdministrateur(Conversation g, String pseudo) {
        if (!g.estAdministrateur(pseudo)) {
            throw new ErreurMessagerie("Seul l'administrateur du groupe (" + g.getCreateur() + ") peut faire cela");
        }
    }
}
