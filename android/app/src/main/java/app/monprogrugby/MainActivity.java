package app.monprogrugby;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        // À enregistrer avant super.onCreate, qui démarre le pont Capacitor
        registerPlugin(LoopixPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
