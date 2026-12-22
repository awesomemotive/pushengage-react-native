jest.mock('../NativePushengageReactNative');

import mockNative from '../NativePushengageReactNative';
import PushEngage from '../index';

/**
 * Tests for behavior the JS facade adds on top of pure native forwarding:
 *   - logout: JS-boundary TypeError on non-string array elements
 *   - identify: whitelisted-key forwarding (drops `as any` extras)
 *   - identify / trackEvent: undefined-valued optional fields are omitted
 *   - module-load side effect: FCM listener auto-enabled once at import
 */

describe('logout JS-boundary validation', () => {
  beforeEach(() => {
    (mockNative.logout as jest.Mock).mockReset();
    (mockNative.logout as jest.Mock).mockResolvedValue(undefined);
  });

  it('passes a valid string array through unchanged', async () => {
    await PushEngage.logout(['email', 'profile_id']);
    expect(mockNative.logout).toHaveBeenCalledWith(['email', 'profile_id']);
  });

  it('passes null through unchanged (default PII fallback)', async () => {
    await PushEngage.logout(null);
    expect(mockNative.logout).toHaveBeenCalledWith(null);
  });

  it('passes an empty array through unchanged', async () => {
    await PushEngage.logout([]);
    expect(mockNative.logout).toHaveBeenCalledWith([]);
  });

  it('rejects with TypeError when the array contains a non-string element', async () => {
    await expect(
      // `as any` simulates a JS caller bypassing TypeScript
      PushEngage.logout(['email', 1 as any, 'phone'])
    ).rejects.toBeInstanceOf(TypeError);

    expect(mockNative.logout).not.toHaveBeenCalled();
  });
});

describe('identify wrapper payload construction', () => {
  beforeEach(() => {
    (mockNative.identify as jest.Mock).mockReset();
    (mockNative.identify as jest.Mock).mockResolvedValue(undefined);
  });

  it('forwards only the fields that were set (no undefined keys)', async () => {
    await PushEngage.identify({ email: 'a@b.c', profile_id: 'u-1' });
    expect(mockNative.identify).toHaveBeenCalledWith({
      email: 'a@b.c',
      profile_id: 'u-1',
    });
  });

  it('drops keys outside the 12-field whitelist (via `as any` escape)', async () => {
    // Intentionally typed as `any` to simulate a JS caller bypassing TS
    // and verify the field-by-field copy drops unknown keys before they
    // reach native.
    const evilFields: any = {
      first_name: 'Alice',
      evil_key: 'should-be-dropped',
    };
    await PushEngage.identify(evilFields);
    expect(mockNative.identify).toHaveBeenCalledWith({ first_name: 'Alice' });
  });
});

describe('trackEvent wrapper payload construction', () => {
  beforeEach(() => {
    (mockNative.trackEvent as jest.Mock).mockReset();
    (mockNative.trackEvent as jest.Mock).mockResolvedValue(undefined);
  });

  it('omits undefined optional fields from the bridge payload', async () => {
    await PushEngage.trackEvent({ eventName: 'view' });
    expect(mockNative.trackEvent).toHaveBeenCalledWith({ eventName: 'view' });
  });

  it('forwards all set fields exactly as provided', async () => {
    await PushEngage.trackEvent({
      eventName: 'purchase',
      data: { sku: 'A1', qty: 2, vip: true },
      profileId: 'u-1',
      provider: 'Custom',
      eventType: 'PushEngage.CustomEvent',
    });
    expect(mockNative.trackEvent).toHaveBeenCalledWith({
      eventName: 'purchase',
      data: { sku: 'A1', qty: 2, vip: true },
      profileId: 'u-1',
      provider: 'Custom',
      eventType: 'PushEngage.CustomEvent',
    });
  });
});

describe('triggerIAMEvent wrapper', () => {
  beforeEach(() => {
    (mockNative.triggerIAMEvent as jest.Mock).mockReset();
    (mockNative.triggerIAMEvent as jest.Mock).mockResolvedValue('ok');
  });

  it('forwards the event name and parameters unchanged', async () => {
    await PushEngage.triggerIAMEvent('onboarding', {
      step: 'complete',
      attempt: 2,
      returning: true,
    });
    expect(mockNative.triggerIAMEvent).toHaveBeenCalledWith('onboarding', {
      step: 'complete',
      attempt: 2,
      returning: true,
    });
  });

  it('coerces omitted parameters to null for the nullable bridge arg', async () => {
    await PushEngage.triggerIAMEvent('onboarding');
    expect(mockNative.triggerIAMEvent).toHaveBeenCalledWith('onboarding', null);
  });
});

describe('setInAppMessageInsets wrapper', () => {
  beforeEach(() => {
    (mockNative.setInAppMessageInsets as jest.Mock).mockReset();
    (mockNative.setInAppMessageInsets as jest.Mock).mockResolvedValue(true);
  });

  it('forwards top and bottom and resolves the native result', async () => {
    await expect(
      PushEngage.setInAppMessageInsets({ top: 8, bottom: 64 })
    ).resolves.toBe(true);
    expect(mockNative.setInAppMessageInsets).toHaveBeenCalledWith(8, 64);
  });

  it('defaults missing values to 0 (standard layout)', async () => {
    await PushEngage.setInAppMessageInsets({ bottom: 50 });
    await PushEngage.setInAppMessageInsets();
    expect(mockNative.setInAppMessageInsets).toHaveBeenNthCalledWith(1, 0, 50);
    expect(mockNative.setInAppMessageInsets).toHaveBeenNthCalledWith(2, 0, 0);
  });

  it('passes through false from native (Android)', async () => {
    (mockNative.setInAppMessageInsets as jest.Mock).mockResolvedValue(false);
    await expect(
      PushEngage.setInAppMessageInsets({ bottom: 50 })
    ).resolves.toBe(false);
  });

  it('rejects negative and non-finite values without a native call', async () => {
    await expect(
      PushEngage.setInAppMessageInsets({ top: -1 })
    ).rejects.toThrow();
    await expect(
      PushEngage.setInAppMessageInsets({ bottom: Number.NaN })
    ).rejects.toThrow();
    await expect(
      PushEngage.setInAppMessageInsets({ bottom: Number.POSITIVE_INFINITY })
    ).rejects.toThrow();
    expect(mockNative.setInAppMessageInsets).not.toHaveBeenCalled();
  });
});

describe('onFcmConfigError native forwarding', () => {
  // Native Android keeps errors reported before a listener is set (up to 32)
  // and replays them when one is set. Codegen emitters drop events with no
  // JS subscriber, so forwarding must start only after the first subscription.
  it('does not enable native forwarding on import', () => {
    jest.isolateModules(() => {
      const freshMock = require('../NativePushengageReactNative')
        .default as typeof mockNative;
      (freshMock.setFcmConfigErrorListenerEnabled as jest.Mock).mockClear();

      require('../index');

      expect(freshMock.setFcmConfigErrorListenerEnabled).not.toHaveBeenCalled();
    });
  });

  it('subscribes before enabling forwarding, and enables it only once', () => {
    jest.isolateModules(() => {
      const freshMock = require('../NativePushengageReactNative')
        .default as typeof mockNative;
      const facade = require('../index').default as typeof PushEngage;
      const enable = freshMock.setFcmConfigErrorListenerEnabled as jest.Mock;
      const emitter = freshMock.onFcmConfigError as unknown as jest.Mock;
      enable.mockClear();
      emitter.mockClear();

      const listener = jest.fn();
      const fake = { remove: jest.fn() };
      emitter.mockReturnValueOnce(fake);
      expect(facade.onFcmConfigError(listener)).toBe(fake);
      expect(emitter).toHaveBeenCalledWith(listener);
      expect(enable).toHaveBeenCalledTimes(1);
      expect(enable).toHaveBeenCalledWith(true);
      expect(emitter.mock.invocationCallOrder[0]!).toBeLessThan(
        enable.mock.invocationCallOrder[0]!
      );

      facade.onFcmConfigError(jest.fn());
      expect(enable).toHaveBeenCalledTimes(1);
    });
  });
});

describe('module-load auto-enable side effect', () => {
  it('calls setIAMCustomActionHandlerEnabled(true) exactly once on first import', () => {
    jest.isolateModules(() => {
      const freshMock = require('../NativePushengageReactNative')
        .default as typeof mockNative;
      (freshMock.setIAMCustomActionHandlerEnabled as jest.Mock).mockClear();

      require('../index');

      expect(freshMock.setIAMCustomActionHandlerEnabled).toHaveBeenCalledTimes(
        1
      );
      expect(freshMock.setIAMCustomActionHandlerEnabled).toHaveBeenCalledWith(
        true
      );
    });
  });
});
