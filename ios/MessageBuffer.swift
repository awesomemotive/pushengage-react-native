import Foundation

/// Cold-boot replay buffer for notification events.
///
/// Background: when iOS launches an app from a tapped push notification, the
/// PushEngage native SDK calls its `notificationOpenHandler` synchronously
/// from inside `setNotificationOpenHandler`. The RN bridge registers that
/// handler during Swift `init()`, but the JS-facing callback is set later
/// by the `.mm` wrapper after `init()` returns. Any notification delivered
/// in that gap would be lost without buffering.
///
/// `MessageBuffer` decouples those two events: deliveries that arrive before
/// the callback is wired are queued; deliveries after fire immediately. When
/// the callback is finally set, any queued messages flush through in arrival
/// order. Access is serialized via NSLock so concurrent deliveries from the
/// SDK are safe.
///
/// The callback emits to React Native's codegen event emitter, which keeps no
/// buffer of its own: messages replayed before the first JS `onValueChanged`
/// listener subscribes are dropped. Only the first pre-callback delivery is
/// recoverable, through `consumeInitialNotification()`.
///
/// With `capturesInitial: false` there is no initial slot: every delivery
/// before the callback is set is queued and replayed (the
/// `onNotificationOpened` stream, whose callback is set only once JS listens,
/// so the cold-boot tap is replayed too).
final class MessageBuffer {
    /// Cap on the replay queue: an app that never listens must not keep
    /// payloads for the process lifetime. Oldest drop first.
    static let maxPendingMessages = 32

    private var callback: (([String: Any]) -> Void)?
    private var pendingMessages: [[String: Any]] = []
    private var initialNotification: [String: Any]?
    private var initialConsumed: Bool = false
    private let capturesInitial: Bool
    private let lock = NSLock()

    init(capturesInitial: Bool = true) {
        self.capturesInitial = capturesInitial
    }

    /// Deliver a notification payload. Fires the callback synchronously if
    /// one is registered, otherwise buffers the payload.
    ///
    /// The first pre-callback delivery — the cold-boot tap — is captured into
    /// the initial-notification slot only, and is exposed exclusively through
    /// `consumeInitialNotification()`. Any subsequent pre-callback deliveries
    /// (rare; would require the SDK to flush more than one queued tap before
    /// `setCallback` runs) are queued for replay through the callback.
    /// Once the callback is registered, deliveries flow through it directly.
    /// The slot and the callback channel never carry the same payload.
    func deliver(_ args: [String: Any]) {
        lock.lock()
        if let cb = callback {
            lock.unlock()
            cb(args)
            return
        }
        if capturesInitial && initialNotification == nil && !initialConsumed {
            initialNotification = args
        } else {
            if pendingMessages.count >= MessageBuffer.maxPendingMessages {
                pendingMessages.removeFirst()
            }
            pendingMessages.append(args)
        }
        lock.unlock()
    }

    /// Register (or replace) the callback and immediately replay any
    /// buffered messages in FIFO order.
    func setCallback(_ callback: @escaping ([String: Any]) -> Void) {
        lock.lock()
        self.callback = callback
        let queued = pendingMessages
        pendingMessages.removeAll()
        lock.unlock()
        queued.forEach { callback($0) }
    }

    /// Remove the callback: later deliveries are queued again until a callback
    /// is set.
    func clearCallback() {
        lock.lock()
        callback = nil
        lock.unlock()
    }

    /// Pop and return the first delivered notification, if any. Idempotent —
    /// returns nil on subsequent calls.
    func consumeInitialNotification() -> [String: Any]? {
        lock.lock()
        let n = initialNotification
        initialNotification = nil
        initialConsumed = true
        lock.unlock()
        return n
    }
}
