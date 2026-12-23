package fr.nolabjfjdj.espacedoc

import org.json.JSONObject
import java.util.Locale

data class WindowsAclPrincipal(
    val user: String,
    val groups: Set<String>,
    val denyOnly: Set<String>
)

data class WindowsAclManifest(
    val principal: WindowsAclPrincipal,
    val entries: Map<String, String>
)

private data class WindowsAce(
    val type: String,
    val flags: String,
    val mask: Int,
    val sid: String
)

private data class WindowsDacl(
    val present: Boolean,
    val nullDacl: Boolean,
    val owner: String?,
    val aces: List<WindowsAce>
)

fun parseWindowsAclManifest(json: String): WindowsAclManifest {
    val root = JSONObject(json)
    val profile = root.optJSONObject("principal")
        ?: throw IllegalStateException("Le manifeste ACL ne contient pas le profil Windows. Démonte puis remonte Z: avec la version mise à jour de rclone-acl.")
    val user = profile.optString("user").uppercase(Locale.ROOT)
    if (user.isBlank()) throw IllegalStateException("Le profil ACL ne contient aucun SID utilisateur.")
    val groups = profile.optJSONArray("groups")?.let { array ->
        (0 until array.length()).map { array.getString(it).uppercase(Locale.ROOT) }.toSet()
    } ?: emptySet()
    val denyOnly = profile.optJSONArray("denyOnly")?.let { array ->
        (0 until array.length()).map { array.getString(it).uppercase(Locale.ROOT) }.toSet()
    } ?: emptySet()
    val rawEntries = root.optJSONObject("entries") ?: JSONObject()
    val entries = mutableMapOf<String, String>()
    val keys = rawEntries.keys()
    while (keys.hasNext()) {
        val rawKey = keys.next()
        val key = normalizeAclPath(rawKey)
        entries[key] = rawEntries.getString(rawKey)
    }
    return WindowsAclManifest(WindowsAclPrincipal(user, groups, denyOnly), entries)
}

private fun normalizeAclPath(path: String): String {
    val clean = path.replace('\\', '/').split('/').filter { it.isNotBlank() && it != "." }
        .fold(mutableListOf<String>()) { parts, part ->
            if (part == "..") {
                if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
            } else parts.add(part)
            parts
        }
    return if (clean.isEmpty()) "/" else "/" + clean.joinToString("/").lowercase(Locale.ROOT)
}

private fun parseWindowsDacl(sddl: String): WindowsDacl {
    val ownerMatch = Regex("(?:^|)O:([^GDS]+)").find(sddl)
    val owner = ownerMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { resolveWindowsSid(it) }
    val daclIndex = sddl.indexOf("D:")
    if (daclIndex < 0) return WindowsDacl(false, false, owner, emptyList())
    val saclIndex = sddl.indexOf("S:", daclIndex + 2)
    val section = if (saclIndex >= 0) sddl.substring(daclIndex + 2, saclIndex) else sddl.substring(daclIndex + 2)
    if (section.startsWith("NO_ACCESS_CONTROL")) return WindowsDacl(true, true, owner, emptyList())
    val matches = Regex("\\(([^()]*)\\)").findAll(section).toList()
    if (section.contains('(') && matches.isEmpty()) throw IllegalArgumentException("DACL SDDL invalide")
    val aces = matches.mapNotNull { match ->
        val parts = match.groupValues[1].split(';')
        if (parts.size != 6) throw IllegalArgumentException("ACE SDDL invalide")
        when (parts[0]) {
            "A", "D" -> WindowsAce(parts[0], parts[1], parseWindowsMask(parts[2]), resolveWindowsSid(parts[5], owner))
            "AU", "AL" -> null
            else -> throw IllegalArgumentException("Type ACE non pris en charge : ${parts[0]}")
        }
    }
    return WindowsDacl(true, false, owner, aces)
}

private fun resolveWindowsSid(value: String, owner: String? = null): String {
    val aliases = mapOf(
        "WD" to "S-1-1-0",
        "AU" to "S-1-5-11",
        "AN" to "S-1-5-7",
        "IU" to "S-1-5-4",
        "SU" to "S-1-5-6",
        "SY" to "S-1-5-18",
        "BA" to "S-1-5-32-544",
        "BU" to "S-1-5-32-545",
        "BG" to "S-1-5-32-546",
        "PU" to "S-1-5-32-547",
        "AO" to "S-1-5-32-548",
        "SO" to "S-1-5-32-549",
        "PO" to "S-1-5-32-550",
        "BO" to "S-1-5-32-551",
        "RE" to "S-1-5-32-552",
        "RD" to "S-1-5-32-555",
        "NO" to "S-1-5-32-556",
        "CO" to (owner ?: "S-1-3-0"),
        "OW" to "S-1-3-4"
    )
    return aliases[value.uppercase(Locale.ROOT)] ?: value.uppercase(Locale.ROOT)
}

private fun parseWindowsMask(value: String): Int {
    val masks = mapOf(
        "FA" to 0x001F01FF,
        "FR" to 0x00120089,
        "FW" to 0x00120116,
        "FX" to 0x001200A0,
        "GA" to 0x10000000,
        "GX" to 0x20000000,
        "GW" to 0x40000000,
        "GR" to 0x80000000.toInt(),
        "MA" to 0x02000000,
        "AS" to 0x01000000,
        "SY" to 0x00100000,
        "WO" to 0x00080000,
        "WD" to 0x00040000,
        "RC" to 0x00020000,
        "SD" to 0x00010000,
        "CR" to 0x00000100,
        "LO" to 0x00000080,
        "DT" to 0x00000040,
        "WP" to 0x00000020,
        "RP" to 0x00000010,
        "SW" to 0x00000008,
        "LC" to 0x00000004,
        "DC" to 0x00000002,
        "CC" to 0x00000001
    )
    if (value.startsWith("0x", true)) return value.substring(2).toLong(16).toInt()
    if (value.isEmpty()) return 0
    var mask = 0
    var index = 0
    while (index < value.length) {
        if (index + 2 > value.length) throw IllegalArgumentException("Masque SDDL invalide")
        val code = value.substring(index, index + 2)
        mask = mask or (masks[code] ?: throw IllegalArgumentException("Droit SDDL non pris en charge : $code"))
        index += 2
    }
    return mask
}

private fun expandGenericMask(mask: Int): Int {
    var result = mask
    if ((result and 0x10000000) != 0) result = (result and 0x0FFFFFFF) or 0x001F01FF
    if ((result and 0x80000000.toInt()) != 0) result = (result and 0x7FFFFFFF) or 0x00120089
    if ((result and 0x40000000) != 0) result = (result and 0xBFFFFFFF.toInt()) or 0x00120116
    if ((result and 0x20000000) != 0) result = (result and 0xDFFFFFFF.toInt()) or 0x001200A0
    return result
}

private fun inheritedDacl(parent: WindowsDacl, isDirectory: Boolean): WindowsDacl {
    if (!parent.present || parent.nullDacl) return WindowsDacl(parent.present, parent.nullDacl, parent.owner, emptyList())
    val inherited = parent.aces.mapNotNull { ace ->
        val objectInherit = ace.flags.contains("OI")
        val containerInherit = ace.flags.contains("CI")
        val noPropagate = ace.flags.contains("NP")
        if (isDirectory && !objectInherit && !containerInherit) return@mapNotNull null
        if (!isDirectory && !objectInherit) return@mapNotNull null
        val flags = buildString {
            if (isDirectory && objectInherit && !containerInherit) append("IO")
            if (!noPropagate) {
                if (objectInherit) append("OI")
                if (containerInherit) append("CI")
            }
            append("ID")
        }
        ace.copy(flags = flags)
    }
    return WindowsDacl(true, false, parent.owner, inherited)
}

private fun effectiveWindowsDacl(path: String, isDirectory: Boolean, entries: Map<String, String>): WindowsDacl {
    val normalized = normalizeAclPath(path)
    entries[normalized]?.let { return parseWindowsDacl(it) }
    if (normalized == "/") {
        return parseWindowsDacl("O:BAG:SYD:P(A;OICI;FA;;;WD)")
    }
    val parentPath = normalized.substringBeforeLast('/', "").ifEmpty { "/" }
    return inheritedDacl(effectiveWindowsDacl(parentPath, true, entries), isDirectory)
}

private fun aceMatches(ace: WindowsAce, principal: WindowsAclPrincipal, owner: String?): Pair<Boolean, Boolean> {
    val sid = if (ace.sid == "S-1-3-4") owner else ace.sid
    val everyone = sid == "S-1-1-0"
    val authenticated = sid == "S-1-5-11"
    val allowMatch = everyone || authenticated || sid == principal.user || sid in principal.groups
    val denyMatch = allowMatch || sid in principal.denyOnly
    return allowMatch to denyMatch
}

fun windowsAclAllowsRead(path: String, isDirectory: Boolean, manifest: WindowsAclManifest): Boolean {
    val dacl = effectiveWindowsDacl(path, isDirectory, manifest.entries)
    if (!dacl.present || dacl.nullDacl) return true
    var remaining = 0x00000001
    for (ace in dacl.aces) {
        if (ace.flags.contains("IO")) continue
        val (allowMatch, denyMatch) = aceMatches(ace, manifest.principal, dacl.owner)
        val mask = expandGenericMask(ace.mask)
        if (ace.type == "D" && denyMatch && (mask and remaining) != 0) return false
        if (ace.type == "A" && allowMatch) remaining = remaining and mask.inv()
        if (remaining == 0) return true
    }
    return false
}

fun windowsAclAllowsWrite(path: String, isDirectory: Boolean, manifest: WindowsAclManifest): Boolean {
    val dacl = effectiveWindowsDacl(path, isDirectory, manifest.entries)
    if (!dacl.present || dacl.nullDacl) return true
    var remaining = 0x00000002
    for (ace in dacl.aces) {
        if (ace.flags.contains("IO")) continue
        val (allowMatch, denyMatch) = aceMatches(ace, manifest.principal, dacl.owner)
        val mask = expandGenericMask(ace.mask)
        if (ace.type == "D" && denyMatch && (mask and remaining) != 0) return false
        if (ace.type == "A" && allowMatch) remaining = remaining and mask.inv()
        if (remaining == 0) return true
    }
    return false
}
