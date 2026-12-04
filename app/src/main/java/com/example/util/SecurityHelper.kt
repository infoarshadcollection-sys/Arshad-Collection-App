package com.example.util

import java.security.MessageDigest
import java.security.SecureRandom

object SecurityHelper {

  private val EMAIL_REGEX = "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$".toRegex()
  private val USERNAME_REGEX = "^[a-zA-Z0-9_]{3,30}$".toRegex()

  fun isValidEmail(email: String): Boolean {
    val trimmed = email.trim()
    return trimmed.isNotEmpty() && EMAIL_REGEX.matches(trimmed)
  }

  fun isValidUsername(username: String): Boolean {
    val trimmed = username.trim()
    return trimmed.isNotEmpty() && USERNAME_REGEX.matches(trimmed)
  }

  fun isValidFullName(fullName: String): Boolean {
    val trimmed = fullName.trim()
    return trimmed.length in 2..60 && trimmed.any { it.isLetter() }
  }

  fun isValidPassword(password: String): Boolean {
    return password.length >= 8
  }

  fun generateSalt(): String {
    val random = SecureRandom()
    val salt = ByteArray(16)
    random.nextBytes(salt)
    return salt.joinToString("") { "%02x".format(it) }
  }

  /**
   * Hashes a password securely using SHA-256 with a unique per-user cryptographic salt
   * and 1000 iterative rounds to prevent rainbow table attacks.
   */
  fun hashPassword(password: String, salt: String): String {
    var result = (password + salt).toByteArray(Charsets.UTF_8)
    val digest = MessageDigest.getInstance("SHA-256")
    for (i in 0 until 1000) {
      digest.update(result)
      result = digest.digest()
    }
    return result.joinToString("") { "%02x".format(it) }
  }

  fun verifyPassword(password: String, salt: String, expectedHash: String): Boolean {
    val computedHash = hashPassword(password, salt)
    return computedHash == expectedHash
  }

  /**
   * Evaluates password strength based on length, mixed casing, digits, and special characters.
   */
  data class PasswordStrength(
    val score: Int, // 0 to 4
    val label: String,
    val progress: Float, // 0.0 to 1.0
    val isAcceptable: Boolean
  )

  fun evaluatePasswordStrength(password: String): PasswordStrength {
    if (password.isEmpty()) {
      return PasswordStrength(0, "Empty", 0.0f, false)
    }
    if (password.length < 8) {
      return PasswordStrength(1, "Too Short (Min. 8 chars)", 0.25f, false)
    }

    var score = 1
    val hasLower = password.any { it.isLowerCase() }
    val hasUpper = password.any { it.isUpperCase() }
    val hasDigit = password.any { it.isDigit() }
    val hasSpecial = password.any { !it.isLetterOrDigit() }

    if (hasLower && hasUpper) score++
    if (hasDigit) score++
    if (hasSpecial) score++

    val label = when (score) {
      1 -> "Weak"
      2 -> "Fair"
      3 -> "Good"
      4 -> "Strong"
      else -> "Very Strong"
    }

    val progress = when (score) {
      1 -> 0.35f
      2 -> 0.60f
      3 -> 0.85f
      else -> 1.0f
    }

    return PasswordStrength(score, label, progress, password.length >= 8)
  }

  /**
   * Generates a cryptographically secure random password with mixed cases, numbers, and symbols.
   */
  fun generateStrongPassword(length: Int = 12): String {
    val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    val lower = "abcdefghijkmnopqrstuvwxyz"
    val digits = "23456789"
    val symbols = "!@#$%^&*"
    val allChars = upper + lower + digits + symbols

    val random = SecureRandom()
    val passwordChars = mutableListOf<Char>()

    // Ensure at least one of each category
    passwordChars.add(upper[random.nextInt(upper.length)])
    passwordChars.add(lower[random.nextInt(lower.length)])
    passwordChars.add(digits[random.nextInt(digits.length)])
    passwordChars.add(symbols[random.nextInt(symbols.length)])

    // Fill remaining
    for (i in 4 until length) {
      passwordChars.add(allChars[random.nextInt(allChars.length)])
    }

    // Shuffle
    passwordChars.shuffle(random)
    return passwordChars.joinToString("")
  }

  /**
   * Generates a secure 6-digit numeric OTP for verification.
   */
  fun generateOtp(): String {
    val random = SecureRandom()
    val number = 100000 + random.nextInt(900000)
    return number.toString()
  }
}
