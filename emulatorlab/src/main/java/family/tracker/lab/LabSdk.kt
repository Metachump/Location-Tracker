package family.tracker.lab

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors

/** Fixed demo project. Initialize only after the Activity's emulator check. No SDK writes. */
internal class LabSdk private constructor(context: Context) {
    companion object {
        // Serialize Activity recreation, old listener callbacks and new account operations.
        val worker = Executors.newSingleThreadExecutor()
        private var instance: LabSdk? = null
        @Synchronized fun get(context: Context): LabSdk = instance ?: LabSdk(context).also { instance=it }
    }
    private val app = FirebaseApp.initializeApp(context.applicationContext,
        FirebaseOptions.Builder().setProjectId("demo-family-tracker")
            .setApplicationId("1:1234567890:android:0123456789abcdef")
            .setApiKey("emulator-only").build(), "synthetic-lab")
    val auth = FirebaseAuth.getInstance(app).apply {
        useEmulator("10.0.2.2",9099)
        // Firebase Auth persists synthetic credentials internally; never restore a prior session.
        signOut()
    }
    val db = FirebaseFirestore.getInstance(app).apply {
        firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        useEmulator("10.0.2.2",8080)
    }
    fun authenticate(email: String, password: String, register: Boolean): String {
        val task = if(register) auth.createUserWithEmailAndPassword(email,password)
                   else auth.signInWithEmailAndPassword(email,password)
        return checkNotNull(Tasks.await(task,20,TimeUnit.SECONDS).user).uid
    }
    fun token(uid: String): String {
        val user=checkNotNull(auth.currentUser)
        check(user.uid==uid)
        return checkNotNull(Tasks.await(user.getIdToken(false),10,TimeUnit.SECONDS).token)
    }
    fun signOut() = auth.signOut()
}
