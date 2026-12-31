package com.example.expensecalculator.data

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import com.example.expensecalculator.util.tr

class AuthRepository(
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
) {
    val currentUser: FirebaseUser? get() = auth.currentUser

    val userFlow: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun signInWithEmail(email: String, password: String) {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
        afterSignIn()
    }

    suspend fun signUpWithEmail(name: String, email: String, password: String) {
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        result.user?.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build())?.await()
        afterSignIn()
        runCatching { sendConfirmation() } // they can send it again from the app
    }

    /** Emails a link that proves the address is theirs. Email invites need it (see firestore.rules). */
    suspend fun sendConfirmation() {
        auth.currentUser?.sendEmailVerification()?.await()
    }

    /** Whether the address is confirmed, with a sign-in token that says so, which the rules read. */
    suspend fun emailConfirmed(user: FirebaseUser): Boolean {
        if (!user.isEmailVerified) runCatching { user.reload().await() }
        if (!user.isEmailVerified) return false
        runCatching {
            if (user.getIdToken(false).await().claims["email_verified"] != true) user.getIdToken(true).await()
        }
        return true
    }

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    /**
     * Shows the system "Sign in with Google" sheet. Needs the web client id that the
     * google-services plugin generates from google-services.json.
     */
    suspend fun signInWithGoogle(activityContext: Context) {
        val clientIdRes = activityContext.resources.getIdentifier(
            "default_web_client_id", "string", activityContext.packageName
        )
        require(clientIdRes != 0) {
            tr("Google sign-in isn't set up in this version of the app.")
        }
        val option = GetSignInWithGoogleOption.Builder(activityContext.getString(clientIdRes)).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = CredentialManager.create(activityContext).getCredential(activityContext, request)
        val credential = result.credential
        require(
            credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) { "Unexpected credential type" }
        val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        afterSignIn()
    }

    suspend fun signOut(context: Context) {
        val uid = auth.currentUser?.uid
        runCatching {
            val token = FirebaseMessaging.getInstance().token.await()
            if (uid != null) {
                db.collection("users").document(uid)
                    .update("fcmTokens", FieldValue.arrayRemove(token)).await()
            }
        }
        auth.signOut()
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }

    suspend fun updateDisplayName(name: String) {
        val user = auth.currentUser ?: return
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
        saveUserDoc(user, name.trim())
    }

    private suspend fun afterSignIn() {
        val user = auth.currentUser ?: return
        saveUserDoc(user, user.displayName)
        registerFcmToken()
    }

    private suspend fun saveUserDoc(user: FirebaseUser, name: String?) {
        db.collection("users").document(user.uid).set(
            mapOf(
                "name" to (name ?: user.email?.substringBefore('@') ?: "Me"),
                "email" to (user.email ?: "").lowercase(),
                "photoUrl" to user.photoUrl?.toString(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
    }

    /** Stores this device's push token so the optional Cloud Function can reach it. */
    suspend fun registerFcmToken(token: String? = null) {
        val uid = auth.currentUser?.uid ?: return
        runCatching {
            val t = token ?: FirebaseMessaging.getInstance().token.await()
            db.collection("users").document(uid)
                .set(mapOf("fcmTokens" to FieldValue.arrayUnion(t)), SetOptions.merge()).await()
        }
    }
}

val FirebaseUser.displayNameOrEmail: String
    get() = displayName?.takeIf { it.isNotBlank() } ?: email?.substringBefore('@') ?: "Me"
