package ma.ensi.messagerie.serveur.reseau;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FournisseurSmsConsole implements ServiceSms {

    private static final Logger LOG = LoggerFactory.getLogger(FournisseurSmsConsole.class);

    @Override
    public void envoyerCode(String numeroTelephone, String code) {
        LOG.info("SMS de verification pour {} : code={}", numeroTelephone, code);
    }
}
