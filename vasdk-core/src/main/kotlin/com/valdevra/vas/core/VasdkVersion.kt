package com.valdevra.vas.core

/**
 * Immutable Semantic Versioning 2.0.0 representation used across VASDK modules
 * for API compatibility checks and module manifest declarations.
 */
data class VasdkVersion(
  val major: Int,
  val minor: Int,
  val patch: Int,
  val preRelease: String? = null,
) : Comparable<VasdkVersion> {

  init {
    require(major >= 0) { "Major version must be >= 0, got $major" }
    require(minor >= 0) { "Minor version must be >= 0, got $minor" }
    require(patch >= 0) { "Patch version must be >= 0, got $patch" }
  }

  val isStable: Boolean get() = major > 0 && preRelease == null

  fun isCompatibleWith(required: VasdkVersion): Boolean {
    if (major != required.major) return false
    if (major == 0 && minor != required.minor) return false
    return this >= required
  }

  override fun compareTo(other: VasdkVersion): Int {
    if (major != other.major) return major.compareTo(other.major)
    if (minor != other.minor) return minor.compareTo(other.minor)
    if (patch != other.patch) return patch.compareTo(other.patch)
    return when {
      preRelease == null && other.preRelease == null -> 0
      preRelease == null -> 1
      other.preRelease == null -> -1
      else -> comparePreRelease(preRelease, other.preRelease)
    }
  }

  private fun comparePreRelease(a: String, b: String): Int {
    val partsA = a.split('.')
    val partsB = b.split('.')
    val minLen = minOf(partsA.size, partsB.size)
    for (i in 0 until minLen) {
      val pa = partsA[i]
      val pb = partsB[i]
      if (pa == pb) continue
      val na = pa.toIntOrNull()
      val nb = pb.toIntOrNull()
      return when {
        na != null && nb != null -> na.compareTo(nb)
        na != null -> -1 // Numeric identifiers have lower precedence than non-numeric per SemVer 2.0.0
        nb != null -> 1
        else -> pa.compareTo(pb)
      }
    }
    return partsA.size.compareTo(partsB.size)
  }

  override fun toString(): String =
    if (preRelease.isNullOrBlank()) "$major.$minor.$patch" else "$major.$minor.$patch-$preRelease"

  companion object {
    val CURRENT = VasdkVersion(0, 1, 0)

    @JvmStatic
    fun parse(raw: String): VasdkVersion {
      val trimmed = raw.trim()
      val dashIndex = trimmed.indexOf('-')
      val corePart = if (dashIndex >= 0) trimmed.substring(0, dashIndex) else trimmed
      val pre = if (dashIndex >= 0) trimmed.substring(dashIndex + 1).ifBlank { null } else null
      val parts = corePart.split('.')
      require(parts.size == 3) { "Invalid semantic version: '$raw'" }
      return VasdkVersion(
        major = parts[0].toIntOrNull() ?: throw IllegalArgumentException("Invalid major version in '$raw'"),
        minor = parts[1].toIntOrNull() ?: throw IllegalArgumentException("Invalid minor version in '$raw'"),
        patch = parts[2].toIntOrNull() ?: throw IllegalArgumentException("Invalid patch version in '$raw'"),
        preRelease = pre,
      )
    }
  }
}
