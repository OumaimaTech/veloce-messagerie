package ma.ensi.messagerie.client.ui;

import ma.ensi.messagerie.client.facade.EcouteurFacade;
import javafx.application.Platform;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.client.facade.MessageChat;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Reçoit les événements du réseau (threads réseau) et les redistribue
 * aux écrans abonnés sur le thread JavaFX, via Platform.runLater.
 */
public class RelaisEvenements implements EcouteurFacade {

    private final List<EcouteurFacade> abonnes = new CopyOnWriteArrayList<>();

    public void abonner(EcouteurFacade l) {
        if (!abonnes.contains(l)) abonnes.add(l);
    }

    public void desabonner(EcouteurFacade l) {
        abonnes.remove(l);
    }

    private void diffuser(Consumer<EcouteurFacade> action) {
        Platform.runLater(() -> abonnes.forEach(action));
    }

    @Override public void onEcriture(String contact) { diffuser(l -> l.onEcriture(contact)); }
    @Override public void onConnexionReussie(Contact moi) { diffuser(l -> l.onConnexionReussie(moi)); }
    @Override public void onConnexionEchouee(String raison) { diffuser(l -> l.onConnexionEchouee(raison)); }
    @Override public void onDeconnexion(String raison) { diffuser(l -> l.onDeconnexion(raison)); }
    @Override public void onInformation(String texte) { diffuser(l -> l.onInformation(texte)); }
    @Override public void onListeUtilisateurs(List<Contact> u) { diffuser(l -> l.onListeUtilisateurs(u)); }
    @Override public void onMessageRecu(MessageChat m) { diffuser(l -> l.onMessageRecu(m)); }
    @Override public void onMessageConfirme(String id, MessageChat m) { diffuser(l -> l.onMessageConfirme(id, m)); }
    @Override public void onHistorique(String c, List<MessageChat> m) { diffuser(l -> l.onHistorique(c, m)); }
    @Override public void onStatutMessage(String id, MessageChat.Statut s) { diffuser(l -> l.onStatutMessage(id, s)); }
    @Override public void onAppelEntrant(InfoAppel a) { diffuser(l -> l.onAppelEntrant(a)); }
    @Override public void onAppelAccepte(InfoAppel a) { diffuser(l -> l.onAppelAccepte(a)); }
    @Override public void onAppelRefuse(InfoAppel a) { diffuser(l -> l.onAppelRefuse(a)); }
    @Override public void onAppelTermine(String id) { diffuser(l -> l.onAppelTermine(id)); }
    @Override public void onImageVideoDistante(String id, BufferedImage i) { diffuser(l -> l.onImageVideoDistante(id, i)); }
    @Override public void onImageVideoLocale(BufferedImage i) { diffuser(l -> l.onImageVideoLocale(i)); }
}
