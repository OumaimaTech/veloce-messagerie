package ma.ensi.messagerie.serveur.reseau;

public interface ServiceSms {

    void envoyerCode(String numeroTelephone, String code) throws SmsException;
}
