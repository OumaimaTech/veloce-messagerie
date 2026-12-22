package ma.ensi.messagerie.client.facade;

import java.io.Serializable;

public record InfoAppel(String id, String appelant, String appele, boolean video) implements Serializable {

    public String autre(String moi) {
        return appelant.equals(moi) ? appele : appelant;
    }
}
