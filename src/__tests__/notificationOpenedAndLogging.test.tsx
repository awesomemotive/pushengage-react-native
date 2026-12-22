jest.mock('../NativePushengageReactNative');

import mockNative from '../NativePushengageReactNative';
import PushEngage from '../index';

/**
 * Tests for the facade logic around `onNotificationOpened`, `setLogLevel`
 * and `setLogHandler`: the payload mapping, starting native forwarding once,
 * level validation, and keeping the `onLog` subscription in step with what
 * the native side accepted.
 */

const asMock = (fn: unknown) => fn as jest.Mock;

/** Returns the listener the facade passed to the given native emitter. */
const nativeListener = (emitter: unknown, call = 0) =>
  asMock(emitter).mock.calls[call][0] as (event: unknown) => void;

describe('onNotificationOpened', () => {
  it('maps a full native event to the public shape', () => {
    const listener = jest.fn();
    PushEngage.onNotificationOpened(listener);
    const emitter = mockNative.onNotificationOpened;
    nativeListener(
      emitter,
      asMock(emitter).mock.calls.length - 1
    )({
      actionType: 'taken',
      actionId: 'btn-1',
      url: 'https://example.com/a',
      urlOpenedBySdk: true,
      notificationId: 'n-1',
      title: 'Title',
      body: 'Body',
      additionalData: { k: 'v' },
    });

    expect(listener).toHaveBeenCalledWith({
      actionType: 'taken',
      actionId: 'btn-1',
      url: 'https://example.com/a',
      urlOpenedBySdk: true,
      notificationId: 'n-1',
      title: 'Title',
      body: 'Body',
      additionalData: { k: 'v' },
    });
  });

  it('turns absent fields into null and an empty additionalData', () => {
    const listener = jest.fn();
    PushEngage.onNotificationOpened(listener);
    const emitter = mockNative.onNotificationOpened;
    nativeListener(
      emitter,
      asMock(emitter).mock.calls.length - 1
    )({
      actionType: 'opened',
      urlOpenedBySdk: false,
    });

    expect(listener).toHaveBeenCalledWith({
      actionType: 'opened',
      actionId: null,
      url: null,
      urlOpenedBySdk: false,
      notificationId: null,
      title: null,
      body: null,
      additionalData: {},
    });
  });

  it('treats an unknown action type as a body tap', () => {
    const listener = jest.fn();
    PushEngage.onNotificationOpened(listener);
    const emitter = mockNative.onNotificationOpened;
    nativeListener(
      emitter,
      asMock(emitter).mock.calls.length - 1
    )({
      actionType: 'something-else',
      urlOpenedBySdk: false,
      additionalData: {},
    });

    expect(listener.mock.calls[0][0].actionType).toBe('opened');
  });

  it('returns the native subscription', () => {
    const fake = { remove: jest.fn() };
    asMock(mockNative.onNotificationOpened).mockReturnValueOnce(fake);
    expect(PushEngage.onNotificationOpened(() => {})).toBe(fake);
  });
});

describe('onNotificationOpened native forwarding', () => {
  it('subscribes before enabling forwarding, and enables it only once', () => {
    jest.isolateModules(() => {
      const native = require('../NativePushengageReactNative').default;
      const facade = require('../index').default;
      asMock(native.onNotificationOpened).mockClear();
      asMock(native.setNotificationOpenedListenerEnabled).mockClear();

      expect(
        native.setNotificationOpenedListenerEnabled
      ).not.toHaveBeenCalled();

      facade.onNotificationOpened(() => {});
      expect(native.setNotificationOpenedListenerEnabled).toHaveBeenCalledTimes(
        1
      );
      expect(native.setNotificationOpenedListenerEnabled).toHaveBeenCalledWith(
        true
      );
      expect(
        asMock(native.onNotificationOpened).mock.invocationCallOrder[0]
      ).toBeLessThan(
        asMock(native.setNotificationOpenedListenerEnabled).mock
          .invocationCallOrder[0]!
      );

      facade.onNotificationOpened(() => {});
      expect(native.setNotificationOpenedListenerEnabled).toHaveBeenCalledTimes(
        1
      );
    });
  });
});

describe('setLogLevel', () => {
  beforeEach(() => {
    asMock(mockNative.setLogLevel).mockReset();
    asMock(mockNative.setLogLevel).mockResolvedValue(true);
  });

  it.each(['verbose', 'debug', 'info', 'warn', 'error', 'none'] as const)(
    'sends %s to native in upper case',
    async level => {
      await expect(PushEngage.setLogLevel(level)).resolves.toBe(true);
      expect(mockNative.setLogLevel).toHaveBeenCalledWith(level.toUpperCase());
    }
  );

  it('passes through false from a platform without log levels', async () => {
    asMock(mockNative.setLogLevel).mockResolvedValueOnce(false);
    await expect(PushEngage.setLogLevel('info')).resolves.toBe(false);
  });

  it('rejects an unknown level with a TypeError without calling native', async () => {
    await expect(PushEngage.setLogLevel('loud' as any)).rejects.toBeInstanceOf(
      TypeError
    );
    await expect(PushEngage.setLogLevel('DEBUG' as any)).rejects.toBeInstanceOf(
      TypeError
    );
    expect(mockNative.setLogLevel).not.toHaveBeenCalled();
  });
});

describe('setLogHandler', () => {
  let removes: jest.Mock[];

  beforeEach(async () => {
    asMock(mockNative.setLogHandlerEnabled).mockReset();
    asMock(mockNative.setLogHandlerEnabled).mockResolvedValue(true);
    await PushEngage.setLogHandler(null);
    removes = [];
    asMock(mockNative.onLog).mockReset();
    asMock(mockNative.onLog).mockImplementation(() => {
      const remove = jest.fn();
      removes.push(remove);
      return { remove };
    });
    asMock(mockNative.setLogHandlerEnabled).mockClear();
  });

  it('subscribes, enables native forwarding and maps records', async () => {
    const handler = jest.fn();
    await expect(PushEngage.setLogHandler(handler)).resolves.toBe(true);

    expect(mockNative.onLog).toHaveBeenCalledTimes(1);
    expect(mockNative.setLogHandlerEnabled).toHaveBeenCalledWith(true);

    nativeListener(mockNative.onLog)({
      level: 'warn',
      tag: 'PushEngage',
      message: 'hello',
    });
    nativeListener(mockNative.onLog)({
      level: 'error',
      tag: 'PushEngage',
      message: 'boom',
      error: 'java.lang.Exception: boom',
    });
    nativeListener(mockNative.onLog)({
      level: 'none',
      tag: 'PushEngage',
      message: 'odd',
    });

    expect(handler.mock.calls.map(c => c[0])).toEqual([
      { level: 'warn', tag: 'PushEngage', message: 'hello', error: null },
      {
        level: 'error',
        tag: 'PushEngage',
        message: 'boom',
        error: 'java.lang.Exception: boom',
      },
      { level: 'debug', tag: 'PushEngage', message: 'odd', error: null },
    ]);
  });

  it('keeps delivering after a handler throws', async () => {
    const handler = jest.fn(() => {
      throw new Error('handler failed');
    });
    await PushEngage.setLogHandler(handler);

    const emit = nativeListener(mockNative.onLog);
    expect(() =>
      emit({ level: 'info', tag: 'PushEngage', message: 'one' })
    ).not.toThrow();
    emit({ level: 'info', tag: 'PushEngage', message: 'two' });
    expect(handler).toHaveBeenCalledTimes(2);
  });

  it('replaces the previous subscription when set again', async () => {
    await PushEngage.setLogHandler(jest.fn());
    await PushEngage.setLogHandler(jest.fn());

    expect(mockNative.onLog).toHaveBeenCalledTimes(2);
    expect(removes[0]).toHaveBeenCalledTimes(1);
    expect(removes[1]).not.toHaveBeenCalled();
  });

  it('null removes the subscription and disables native forwarding', async () => {
    await PushEngage.setLogHandler(jest.fn());
    await expect(PushEngage.setLogHandler(null)).resolves.toBe(true);

    expect(removes[0]).toHaveBeenCalledTimes(1);
    expect(mockNative.setLogHandlerEnabled).toHaveBeenLastCalledWith(false);
    expect(mockNative.onLog).toHaveBeenCalledTimes(1);
  });

  it('drops the subscription when native resolves false (iOS)', async () => {
    asMock(mockNative.setLogHandlerEnabled).mockResolvedValueOnce(false);
    await expect(PushEngage.setLogHandler(jest.fn())).resolves.toBe(false);
    expect(removes[0]).toHaveBeenCalledTimes(1);

    // A later set must not remove the dropped subscription a second time.
    await PushEngage.setLogHandler(jest.fn());
    expect(removes[0]).toHaveBeenCalledTimes(1);
  });

  it('drops the subscription and rethrows when native rejects', async () => {
    const failure = new Error('native failed');
    asMock(mockNative.setLogHandlerEnabled).mockRejectedValueOnce(failure);
    await expect(PushEngage.setLogHandler(jest.fn())).rejects.toBe(failure);
    expect(removes[0]).toHaveBeenCalledTimes(1);
  });
});
