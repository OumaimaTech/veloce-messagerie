package ma.ensi.messagerie.client.facade;

import ma.ensi.messagerie.commun.protocole.DonneesGroupe;

/**
 * Réglages d'une discussion pour l'utilisateur connecté.
 *
 * @param contact interlocuteur ; pour un groupe, son identifiant et son nom
 * @param groupe  membres et administrateur, ou null pour une discussion à deux
 */
public record Discussion(Contact contact, boolean archivee, boolean nonLue, DonneesGroupe groupe) {
}
