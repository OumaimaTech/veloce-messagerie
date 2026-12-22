package ma.ensi.messagerie.client.reseau;

import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import ma.ensi.messagerie.audio.GestionnaireAudio;
import ma.ensi.messagerie.audio.HautParleurJavaSound;
import ma.ensi.messagerie.audio.MicrophoneJavaSound;

public interface FabriqueAudio {

    ClientAudioReseau creer(String appelId, String utilisateur, String destinataire, String hote, int portAudio,
                            String jeton) throws IOException;

    static FabriqueAudio systeme() {
        return systeme(message -> System.getLogger("audio").log(System.Logger.Level.WARNING, message));
    }

    static FabriqueAudio systeme(Consumer<String> avertir) {
        return systeme(avertir, GestionnaireAudio::new);
    }

    static FabriqueAudio systeme(Consumer<String> avertir, Supplier<GestionnaireAudio> creer) {
        return (id, moi, autre, hote, port, jeton) -> {
            GestionnaireAudio audio = creer.get();
            try {
                var client = new ClientAudioReseau(id, moi, autre, hote, port, jeton,
                        new MicrophoneJavaSound(audio, avertir), new HautParleurJavaSound(audio));
                audio.demarrerEnAppel(avertir, true);
                return client;
            } catch (RuntimeException e) {
                audio.close();
                throw e;
            }
        };
    }
}
