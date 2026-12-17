package family.tracker.core

/**
 * Offline policy experiment only. These values stand for identities already
 * verified by a trusted service; a client-supplied ID or epoch is NOT proof.
 * No authentication, persistence, transport or Android integration here.
 */
data class VerifiedLabDevice(val account: String, val device: String, val generation: Long) {
    init { require(account.isNotBlank() && device.isNotBlank() && generation > 0) }
}

/** Model one authorized device per account, with compare-and-set replacement. */
class DeviceReplacementPolicy(initial: VerifiedLabDevice) {
    class Consent internal constructor(
        internal val device: VerifiedLabDevice,
        internal val pairing: String
    )

    private var current = initial
    private var pairing: String? = null
    private var pending: Consent? = null
    private var enabled: Consent? = null

    @Synchronized fun isCurrent(device: VerifiedLabDevice) = device == current

    /** Caller represents a trusted, freshly reauthenticated replacement request. */
    @Synchronized fun replace(
        expected: VerifiedLabDevice,
        newDevice: String,
        freshlyReauthenticated: Boolean
    ): VerifiedLabDevice? {
        if (!freshlyReauthenticated || expected != current || newDevice.isBlank() ||
            newDevice == current.device || current.generation == Long.MAX_VALUE) return null
        current = VerifiedLabDevice(current.account, newDevice, current.generation + 1)
        pairing = null
        pending = null
        enabled = null
        return current
    }

    /** Only the current device and a trusted current pairing may request consent. */
    @Synchronized fun begin(
        device: VerifiedLabDevice, confirmedPairing: String
    ): Consent? {
        if (device != current || confirmedPairing.isBlank()) return null
        pairing = confirmedPairing
        enabled = null
        return Consent(device, confirmedPairing).also { pending = it }
    }

    @Synchronized fun confirm(ticket: Consent): Boolean {
        if (ticket !== pending || ticket.device != current || ticket.pairing != pairing) return false
        pending = null
        enabled = ticket
        return true
    }

    /** A queued publication must carry the original confirmed consent identity. */
    @Synchronized fun permitsPublish(
        device: VerifiedLabDevice, confirmedPairing: String, ticket: Consent
    ): Boolean = device == current && ticket === enabled &&
        ticket.device == device && ticket.pairing == confirmedPairing && pairing == confirmedPairing

    @Synchronized fun stop(device: VerifiedLabDevice): Boolean {
        if (device != current) return false
        pending = null
        enabled = null
        pairing = null
        return true
    }
}
