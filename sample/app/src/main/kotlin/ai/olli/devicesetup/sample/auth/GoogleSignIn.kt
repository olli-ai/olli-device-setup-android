package ai.olli.devicesetup.sample.auth

import android.app.Activity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

/**
 * "Sign in with Google" through Credential Manager: returns the Google ID token that the backend
 * verifies. [webClientId] is the OAuth *Web* client ID of the backend's Google Cloud project
 * (sample.google.webClientId in local.properties).
 */
class GoogleSignIn(private val activity: Activity, private val webClientId: String) {

    private val credentialManager = CredentialManager.create(activity)

    /** The ID token, or null when the user cancelled. Throws [AuthException] on any other failure. */
    suspend fun requestIdToken(): String? {
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
            .build()
        val credential = try {
            credentialManager.getCredential(activity, request).credential
        } catch (e: GetCredentialCancellationException) {
            return null
        } catch (e: NoCredentialException) {
            throw AuthException("No Google account available on this device", e)
        } catch (e: GetCredentialException) {
            // e.g. "[28444] Developer console is not set up correctly": the Web client ID, or the
            // Android OAuth client (package + SHA-1 of the signing key) of the same Cloud project.
            throw AuthException("Google login failed: ${e.message ?: e.type}", e)
        }
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw AuthException("Google login failed: unexpected credential ${credential.type}")
        }
        return try {
            GoogleIdTokenCredential.createFrom(credential.data).idToken
        } catch (e: GoogleIdTokenParsingException) {
            throw AuthException("Google login failed: invalid ID token", e)
        }
    }

    /** Forgets the selected Google account, so the next login shows the account picker again. */
    suspend fun signOut() {
        runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
    }
}
