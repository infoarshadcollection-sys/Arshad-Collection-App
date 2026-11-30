package com.example.data.firebase

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class OperationType(val value: String) {
  CREATE("create"),
  UPDATE("update"),
  DELETE("delete"),
  LIST("list"),
  GET("get"),
  WRITE("write")
}

object FirebaseErrorHandler {
  private const val TAG = "FirestoreError"

  fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
  ): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
      ?: causes.firstOrNull { it !is CancellationException }
      ?: exception

    val currentUser = try {
      FirebaseAuth.getInstance().currentUser
    } catch (_: Throwable) {
      null
    }

    val providerInfoList = try {
      currentUser?.providerData?.map { provider ->
        JSONObject().apply {
          put("providerId", provider.providerId)
          put("email", provider.email)
        }
      } ?: emptyList()
    } catch (_: Throwable) {
      emptyList()
    }

    val authInfoJson = JSONObject().apply {
      put("userId", currentUser?.uid)
      put("email", currentUser?.email)
      put("emailVerified", currentUser?.isEmailVerified)
      put("tenantId", currentUser?.tenantId)
      put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
      put("error", rootError.message ?: rootError.toString())
      put("operationType", operationType.value)
      put("path", path)
      put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    try {
      Log.e(TAG, "Firestore Error: $jsonString")
    } catch (_: Throwable) {
    }
    return jsonString
  }

  fun unwrapFirestoreException(error: Throwable): Throwable {
    val causes = generateSequence(error) { it.cause }
    return causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull() ?: error
  }

  fun formatUserFacingError(error: Throwable, fallback: String): String {
    val root = unwrapFirestoreException(error)
    val msg = root.message.orEmpty()
    val code = (root as? FirebaseFirestoreException)?.code
    return when {
      code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
        msg.contains("PERMISSION_DENIED", ignoreCase = true) ->
        "Firebase permission denied. Ensure your account is signed in with verified Firebase session access."
      code == FirebaseFirestoreException.Code.UNAUTHENTICATED ||
        msg.contains("UNAUTHENTICATED", ignoreCase = true) ->
        "Firebase authentication required. Please sign out and sign in again to refresh Firebase access."
      code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ||
        msg.contains("Quota exceeded", ignoreCase = true) ->
        "Firebase Firestore daily quota reached. Quota resets tomorrow or upgrade Firebase plan."
      code == FirebaseFirestoreException.Code.UNAVAILABLE ||
        msg.contains("UNAVAILABLE", ignoreCase = true) ||
        msg.contains("offline", ignoreCase = true) ->
        "Firestore is currently offline; changes will sync when connection restores."
      msg.isNotBlank() -> msg
      else -> fallback
    }
  }
}

suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
  addOnSuccessListener { result ->
    if (cont.isActive) {
      cont.resume(result)
    }
  }
  addOnFailureListener { exception ->
    if (cont.isActive) {
      cont.resumeWithException(exception)
    }
  }
  addOnCanceledListener {
    if (cont.isActive) {
      cont.cancel()
    }
  }
}
