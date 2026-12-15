package com.runnerpulse.connect;
import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;
public class PermissionRationaleActivity extends Activity {
 @Override public void onCreate(Bundle b){super.onCreate(b);
 TextView t=new TextView(this);t.setPadding(40,70,40,40);t.setTextSize(18);
 t.setText("Runner Pulse Connect legge i dati Health Connect che autorizzi, per mostrare allenamenti, passi, sonno, frequenza cardiaca, VO2 max e calorie e sincronizzare i riepiloghi con il tuo account Runner Pulse. Puoi gestire o revocare i permessi nelle impostazioni di Health Connect. Samsung Health: vengono letti i dati condivisi da Samsung quando selezioni questa fonte. / Runner Pulse Connect reads the Health Connect data you authorise to display workouts, steps, sleep, heart rate, VO2 max and calories and sync summaries to your Runner Pulse account. Manage or revoke permissions in Health Connect settings.");
 setContentView(t);
 }
}
