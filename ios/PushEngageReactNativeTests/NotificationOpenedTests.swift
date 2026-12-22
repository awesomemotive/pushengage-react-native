import XCTest
@testable import pushengage_react_native

/// Tests for the `onNotificationOpened` stream (its no-slot MessageBuffer,
/// payload shape and enable/disable wiring) and the Android-only logging
/// methods' iOS answers.
final class NotificationOpenedTests: XCTestCase {

    // MARK: - MessageBuffer(capturesInitial: false)

    func test_noInitialSlot_firstDeliveryIsReplayed() {
        let buffer = MessageBuffer(capturesInitial: false)
        buffer.deliver(["n": 1])
        buffer.deliver(["n": 2])

        var received: [Int] = []
        buffer.setCallback { received.append($0["n"] as! Int) }

        XCTAssertEqual(received, [1, 2])
        XCTAssertNil(buffer.consumeInitialNotification())
    }

    func test_queue_keepsOnlyTheNewestMessages() {
        let buffer = MessageBuffer(capturesInitial: false)
        let total = MessageBuffer.maxPendingMessages + 5
        for n in 0..<total { buffer.deliver(["n": n]) }

        var received: [Int] = []
        buffer.setCallback { received.append($0["n"] as! Int) }

        XCTAssertEqual(received, Array(5..<total))
    }

    func test_queue_capAlsoAppliesWithInitialSlot() {
        let buffer = MessageBuffer()
        let total = MessageBuffer.maxPendingMessages + 3
        for n in 0..<total { buffer.deliver(["n": n]) }

        var received: [Int] = []
        buffer.setCallback { received.append($0["n"] as! Int) }

        // Delivery 0 is the cold-boot slot; 1...total-1 were queued and the
        // oldest 2 of those were dropped.
        XCTAssertEqual(buffer.consumeInitialNotification()?["n"] as? Int, 0)
        XCTAssertEqual(received, Array(3..<total))
    }

    func test_clearCallback_queuesAgainUntilNextCallback() {
        let buffer = MessageBuffer(capturesInitial: false)
        var first: [Int] = []
        buffer.setCallback { first.append($0["n"] as! Int) }
        buffer.deliver(["n": 1])

        buffer.clearCallback()
        buffer.deliver(["n": 2])
        XCTAssertEqual(first, [1])

        var second: [Int] = []
        buffer.setCallback { second.append($0["n"] as! Int) }
        XCTAssertEqual(second, [2])
    }

    // MARK: - NotificationOpenedPayload

    func test_payload_buttonTap_carriesEveryField() {
        let payload = NotificationOpenedPayload.make(
            taken: true, actionID: "b1", url: "https://example.com/b",
            urlOpenedBySdk: true, tag: "n-1", title: "Title", body: "Body",
            additionalData: ["k": "v"])

        XCTAssertEqual(payload["actionType"] as? String, "taken")
        XCTAssertEqual(payload["actionId"] as? String, "b1")
        XCTAssertEqual(payload["url"] as? String, "https://example.com/b")
        XCTAssertEqual(payload["urlOpenedBySdk"] as? Bool, true)
        XCTAssertEqual(payload["notificationId"] as? String, "n-1")
        XCTAssertEqual(payload["title"] as? String, "Title")
        XCTAssertEqual(payload["body"] as? String, "Body")
        XCTAssertEqual(payload["additionalData"] as? [String: String], ["k": "v"])
        XCTAssertEqual(payload.count, 8)
    }

    func test_payload_bareBodyTap_leavesOutAbsentFields() {
        let payload = NotificationOpenedPayload.make(
            taken: false, actionID: nil, url: nil, urlOpenedBySdk: false,
            tag: "", title: nil, body: nil, additionalData: nil)

        XCTAssertEqual(payload["actionType"] as? String, "opened")
        XCTAssertEqual(payload["urlOpenedBySdk"] as? Bool, false)
        XCTAssertEqual(payload["additionalData"] as? [String: String], [:])
        XCTAssertEqual(Set(payload.keys), ["actionType", "urlOpenedBySdk", "additionalData"])
    }

    // MARK: - Bridge wiring

    func test_enabled_replaysKeptTapsThroughTheCallback() {
        let bridge = PushEngageReactNative()
        bridge.openBuffer.deliver(["actionType": "opened"])

        var received: [[String: Any]] = []
        bridge.setNotificationOpenedCallback { received.append($0) }
        XCTAssertTrue(received.isEmpty, "setting the callback alone must not start forwarding")

        bridge.setNotificationOpenedListenerEnabled(true)
        XCTAssertEqual(received.count, 1)

        bridge.openBuffer.deliver(["actionType": "taken"])
        XCTAssertEqual(received.count, 2)
    }

    func test_disabled_stopsForwarding() {
        let bridge = PushEngageReactNative()
        var received = 0
        bridge.setNotificationOpenedCallback { _ in received += 1 }
        bridge.setNotificationOpenedListenerEnabled(true)
        bridge.setNotificationOpenedListenerEnabled(false)

        bridge.openBuffer.deliver(["actionType": "opened"])
        XCTAssertEqual(received, 0)
    }

    func test_enabledWithoutCallback_keepsQueueing() {
        let bridge = PushEngageReactNative()
        bridge.setNotificationOpenedListenerEnabled(true)
        bridge.openBuffer.deliver(["actionType": "opened"])

        var received = 0
        bridge.setNotificationOpenedCallback { _ in received += 1 }
        bridge.setNotificationOpenedListenerEnabled(true)
        XCTAssertEqual(received, 1)
    }

    // MARK: - Android-only logging

    func test_setLogLevel_resolvesFalse() {
        let bridge = PushEngageReactNative()
        let exp = expectation(description: "resolves false")
        bridge.setLogLevel(
            "DEBUG",
            resolve: { value in
                XCTAssertEqual(value as? Bool, false)
                exp.fulfill()
            },
            reject: { _, _, _ in XCTFail("must not reject") })
        wait(for: [exp], timeout: 1.0)
    }

    func test_setLogHandlerEnabled_resolvesFalse() {
        let bridge = PushEngageReactNative()
        let exp = expectation(description: "resolves false")
        bridge.setLogHandlerEnabled(
            true,
            resolve: { value in
                XCTAssertEqual(value as? Bool, false)
                exp.fulfill()
            },
            reject: { _, _, _ in XCTFail("must not reject") })
        wait(for: [exp], timeout: 1.0)
    }
}
