/**
 * Guards the Android bridge against React Native base-class APIs that compile on
 * our own toolchain but break consumer apps on other React Native versions.
 *
 * The bridge ships as source in node_modules and is compiled by the consumer
 * app's Gradle and Kotlin, so what matters is every React Native version we
 * claim to support (peerDependencies), not the one in our devDependencies.
 *
 * - `currentActivity` (property syntax): since RN 0.81 `ReactContextBaseJavaModule`
 *   is Kotlin and declares `protected fun getCurrentActivity()`. Older Kotlin
 *   (RN 0.86 ships 2.1.20) still accepts property syntax through the generated
 *   Java spec class; Kotlin 2.3 (RN 0.89 ships 2.3.21) rejects it with
 *   "Function invocation 'getCurrentActivity()' expected", so 1.1.0 did not
 *   build on RN 0.89. Use
 *   `reactApplicationContext.currentActivity`, which React Native's own
 *   deprecation note names and which compiles on every supported version.
 *
 * This is a fast static check for `yarn test`; `yarn test:native-compat`
 * builds real apps on the oldest and newest supported React Native.
 */
import * as fs from 'fs';
import * as path from 'path';

const ANDROID_SRC = path.resolve(
  __dirname,
  '..',
  '..',
  'android',
  'src',
  'main'
);

function kotlinFiles(dir: string): string[] {
  return fs.readdirSync(dir, { withFileTypes: true }).flatMap(e => {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) return kotlinFiles(p);
    return e.name.endsWith('.kt') ? [p] : [];
  });
}

// Blank out comments and string literals, keeping line numbers.
function code(text: string): string {
  return text
    .replace(/\/\*[\s\S]*?\*\//g, m => m.replace(/[^\n]/g, ' '))
    .replace(/"(?:\\.|[^"\\\n])*"/g, m => ' '.repeat(m.length))
    .replace(/\/\/.*$/gm, m => ' '.repeat(m.length));
}

// `currentActivity` read on the module itself: bare, or through this/super.
// `reactApplicationContext.currentActivity` (or any other receiver) is fine.
const BARE_CURRENT_ACTIVITY =
  /(^|[^.\w])currentActivity\b|\b(this|super)\.currentActivity\b/;

export function bareCurrentActivity(text: string): number[] {
  return code(text)
    .split('\n')
    .flatMap((line, i) => (BARE_CURRENT_ACTIVITY.test(line) ? [i + 1] : []));
}

describe('Android bridge React Native API compatibility', () => {
  it('finds the bridge sources', () => {
    expect(kotlinFiles(ANDROID_SRC).length).toBeGreaterThan(0);
  });

  it('never reads currentActivity with property syntax on the module', () => {
    const hits = kotlinFiles(ANDROID_SRC).flatMap(f =>
      bareCurrentActivity(fs.readFileSync(f, 'utf8')).map(
        line => `${path.relative(ANDROID_SRC, f)}:${line}`
      )
    );
    expect(hits).toEqual([]);
  });

  it('flags only the forms that break on Kotlin 2.3', () => {
    const sample = [
      'val a = currentActivity', // 1: breaks
      'val b = this.currentActivity', // 2: breaks
      'val c = reactApplicationContext.currentActivity', // 3: fine
      'val d = getCurrentActivity()', // 4: fine (deprecated, but compiles)
      '// currentActivity in a comment', // 5: ignored
      'log("currentActivity")', // 6: ignored
      'val e = (currentActivity ?: return)', // 7: breaks
      'val currentActivityName = "x"', // 8: different name
    ].join('\n');
    expect(bareCurrentActivity(sample)).toEqual([1, 2, 7]);
  });
});
