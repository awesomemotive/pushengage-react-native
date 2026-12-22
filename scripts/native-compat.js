/**
 * Native build compatibility check: builds this SDK inside fresh React Native
 * apps, on the oldest React Native we claim to support (peerDependencies) and
 * on the latest release, for Android and iOS.
 *
 * Why: the bridge ships as source in node_modules and is compiled by the
 * consumer app's own Gradle/Kotlin and Xcode, so a change that builds in our
 * example app (one React Native version) can still break every app on another
 * version. 1.1.0 failed to compile on React Native 0.89 (Kotlin 2.3) this way.
 * The codegen matrix (`yarn test`) only covers the JS spec, not native code.
 *
 * Usage:
 *   yarn test:native-compat                       # min + latest, android + ios
 *   yarn test:native-compat --rn 0.78.3,0.89.1    # explicit versions ("min", "latest" also work)
 *   yarn test:native-compat --platform android
 *   yarn test:native-compat --package ./x.tgz     # an npm spec or tarball instead of packing this checkout
 *   yarn test:native-compat --android-maven ~/.m2/repository   # extra Maven repo (unreleased native SDK)
 *   yarn test:native-compat --keep                # keep the temp apps
 *   yarn test:native-compat --use-frameworks static   # iOS Podfile linkages to build, comma-separated
 *
 * iOS builds once per linkage: dynamic, static and none (no use_frameworks!,
 * React Native's default) by default. The SDK supports all three, and apps
 * using React Native Firebase need static.
 *
 * When the SDK build fails, the same app is rebuilt without the SDK: if that
 * fails too, the toolchain cannot build that React Native version at all and
 * the result is "could not run", not an SDK failure.
 *
 * Exit: 0 every build passed; 1 the SDK broke at least one build; 2 could not run.
 */
const { spawnSync } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');

const ROOT = path.resolve(__dirname, '..');
const PKG = JSON.parse(
  fs.readFileSync(path.join(ROOT, 'package.json'), 'utf8')
);
const APP = 'PECompat';
const LOG_TAIL = 40;
const LINKAGES = ['dynamic', 'static', 'none'];

function parseArgs(argv) {
  const opts = {
    rn: ['min', 'latest'],
    platform: ['android', 'ios'],
    cli: 'latest',
    keep: false,
    useFrameworks: LINKAGES,
  };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    const val = () => {
      if (i + 1 >= argv.length) throw new Error(`${a} needs a value`);
      return argv[++i];
    };
    if (a === '--rn') opts.rn = val().split(',');
    else if (a === '--platform') opts.platform = val().split(',');
    else if (a === '--package') opts.package = val();
    else if (a === '--android-maven') opts.androidMaven = path.resolve(val());
    else if (a === '--cli') opts.cli = val();
    else if (a === '--keep') opts.keep = true;
    else if (a === '--use-frameworks') opts.useFrameworks = val().split(',');
    else throw new Error(`unknown argument ${a}`);
  }
  for (const p of opts.platform)
    if (!['android', 'ios'].includes(p))
      throw new Error(`unknown platform ${p}`);
  for (const l of opts.useFrameworks)
    if (!LINKAGES.includes(l))
      throw new Error(
        `unknown --use-frameworks ${l} (use ${LINKAGES.join(', ')})`
      );
  if (opts.platform.includes('ios') && process.platform !== 'darwin')
    throw new Error('iOS builds need macOS');
  return opts;
}

class CouldNotRun extends Error {}

function run(cmd, args, cwd, log, env = {}) {
  fs.appendFileSync(log, `\n$ ${cmd} ${args.join(' ')}   (in ${cwd})\n`);
  const fd = fs.openSync(log, 'a');
  try {
    const r = spawnSync(cmd, args, {
      cwd,
      stdio: ['ignore', fd, fd],
      env: { ...process.env, ...env },
    });
    if (r.error) throw new CouldNotRun(`${cmd}: ${r.error.message}`);
    return r.status === 0;
  } finally {
    fs.closeSync(fd);
  }
}

function must(ok, what, log) {
  if (!ok) throw new CouldNotRun(`${what} failed (log: ${log})`);
}

function npmView(spec) {
  const r = spawnSync('npm', ['view', spec, 'version', '--json'], {
    encoding: 'utf8',
  });
  if (r.status !== 0)
    throw new CouldNotRun(`npm view ${spec}: ${(r.stderr || '').trim()}`);
  const v = JSON.parse(r.stdout);
  return Array.isArray(v) ? v[v.length - 1] : v;
}

// "min" = newest patch of the lowest minor in peerDependencies (">=0.78.0" -> 0.78.x).
function resolveVersion(v) {
  if (v === 'latest') return npmView('react-native@latest');
  if (v === 'min') {
    const m = /(\d+)\.(\d+)\.\d+/.exec(
      PKG.peerDependencies['react-native'] || ''
    );
    if (!m)
      throw new Error(
        `cannot read a minimum from peerDependencies.react-native "${PKG.peerDependencies['react-native']}"`
      );
    return npmView(`react-native@~${m[1]}.${m[2]}.0`);
  }
  return v;
}

function tail(log) {
  const lines = fs.readFileSync(log, 'utf8').split('\n');
  const err = lines.findIndex(l =>
    /^e: |error:|What went wrong|\*\* BUILD FAILED|FAILURE:/.test(l)
  );
  return (err >= 0 ? lines.slice(err, err + 12) : lines.slice(-LOG_TAIL)).join(
    '\n'
  );
}

function packSdk(tmp, log) {
  // npm pack runs `prepare` (bob build), so lib/ is fresh.
  must(
    run('npm', ['pack', '--pack-destination', tmp, '--silent'], ROOT, log),
    'npm pack',
    log
  );
  const tgz = fs.readdirSync(tmp).find(f => f.endsWith('.tgz'));
  if (!tgz) throw new CouldNotRun(`npm pack wrote no tarball (log: ${log})`);
  return path.join(tmp, tgz);
}

function createApp(dir, rn, cli, log) {
  must(
    run(
      'npx',
      [
        '--yes',
        `@react-native-community/cli@${cli}`,
        'init',
        APP,
        '--version',
        rn,
        '--directory',
        'app',
        '--skip-git-init',
        '--install-pods',
        'false',
        '--pm',
        'npm',
      ],
      dir,
      log
    ),
    `react-native init ${rn}`,
    log
  );
  return path.join(dir, 'app');
}

// A Maven repo for an unreleased native Android SDK (--android-maven). JitPack,
// where released ones live, is added to every app by React Native's Gradle plugin.
function addMavenRepo(app, repo) {
  const f = path.join(app, 'android', 'build.gradle');
  fs.appendFileSync(
    f,
    `\nallprojects {\n  repositories {\n    maven { url = uri("${repo}") }\n  }\n}\n`
  );
}

function buildAndroid(app, log, _target) {
  return run(
    './gradlew',
    ['assembleDebug', '--no-daemon', '-PreactNativeArchitectures=arm64-v8a'],
    path.join(app, 'android'),
    log
  );
}

// Xcode 26.4+ (Apple clang 21) rejects the consteval in fmt 11, which React
// Native bundled until 0.83.5 (fmt 12.1.0 from then on), so a blank app on an
// older React Native does not build for iOS. Apps on those versions already
// carry this Podfile workaround (it is in our README), so apply it here too:
// otherwise the oldest supported version can never be checked on iOS.
// `-DFMT_USE_CONSTEVAL=0` does not work: fmt 11.0.2 redefines it unguarded.
const FMT_WORKAROUND = `
  # PushEngage native-compat: fmt 11 vs Xcode 26.4+ (see README).
  fmt_base = File.join(installer.sandbox.root, 'fmt', 'include', 'fmt', 'base.h')
  if File.exist?(fmt_base) && File.read(fmt_base).include?('#  define FMT_USE_CONSTEVAL 1')
    File.chmod(0644, fmt_base)
    File.write(fmt_base, File.read(fmt_base).gsub('#  define FMT_USE_CONSTEVAL 1', '#  define FMT_USE_CONSTEVAL 0'))
  end
`;

function bundledFmtMajor(app) {
  const spec = path.join(
    app,
    'node_modules',
    'react-native',
    'third-party-podspecs',
    'fmt.podspec'
  );
  const m = fs.existsSync(spec)
    ? /spec\.version\s*=\s*"(\d+)\./.exec(fs.readFileSync(spec, 'utf8'))
    : null;
  return m ? Number(m[1]) : null;
}

function applyFmtWorkaround(app, log) {
  const major = bundledFmtMajor(app);
  if (major === null || major >= 12) return;
  const podfile = path.join(app, 'ios', 'Podfile');
  const text = fs.readFileSync(podfile, 'utf8');
  if (text.includes('PushEngage native-compat: fmt')) return;
  const hook = /post_install do \|installer\|\n/;
  if (!hook.test(text))
    throw new CouldNotRun(
      `no post_install block in ${podfile} for the fmt ${major} workaround`
    );
  fs.writeFileSync(
    podfile,
    text.replace(hook, m => m + FMT_WORKAROUND)
  );
  fs.appendFileSync(
    log,
    `\n[native-compat] fmt ${major}: applied the Xcode 26.4+ Podfile workaround\n`
  );
}

// The template Podfile reads USE_FRAMEWORKS; leaving it unset means no
// use_frameworks!, React Native's default.
function buildIos(app, log, target) {
  const ios = path.join(app, 'ios');
  applyFmtWorkaround(app, log);
  if (
    !run('pod', ['install'], ios, log, {
      ...(target.linkage === 'none' ? {} : { USE_FRAMEWORKS: target.linkage }),
      // CocoaPods crashes without a UTF-8 locale (e.g. from launchd or a bare shell).
      LANG: 'en_US.UTF-8',
      LC_ALL: 'en_US.UTF-8',
    })
  )
    return false;
  return run(
    'xcodebuild',
    [
      '-workspace',
      `${APP}.xcworkspace`,
      '-scheme',
      APP,
      '-configuration',
      'Debug',
      '-sdk',
      'iphonesimulator',
      '-arch',
      'arm64',
      '-derivedDataPath',
      derivedData(app, target),
      'CODE_SIGNING_ALLOWED=NO',
      'build',
    ],
    ios,
    log
  );
}

function derivedData(app, target) {
  return path.join(app, `DerivedData-${target.linkage}`);
}

const BUILD = { android: buildAndroid, ios: buildIos };

// One Android build; one iOS build per linkage.
function targets(opts) {
  return opts.platform.flatMap(p =>
    p === 'ios'
      ? opts.useFrameworks.map(linkage => ({
          platform: p,
          linkage,
          label: `ios-${linkage}`,
        }))
      : [{ platform: p, label: p }]
  );
}

function checkVersion(rn, opts, tgz, work) {
  const dir = fs.mkdtempSync(path.join(work, `rn-${rn}-`));
  const log = path.join(dir, 'build.log');
  const results = [];
  try {
    const app = createApp(dir, rn, opts.cli, log);
    must(
      run('npm', ['install', '--no-audit', '--no-fund', tgz], app, log),
      `npm install ${tgz}`,
      log
    );
    if (opts.androidMaven) addMavenRepo(app, opts.androidMaven);
    for (const t of targets(opts)) {
      const p = t.label;
      const plog = path.join(dir, `${p}.log`);
      const passed = BUILD[t.platform](app, plog, t);
      if (passed) results.push({ rn, platform: p, status: 'pass' });
      else {
        // Rebuild without the SDK to tell an SDK failure from a toolchain that cannot build this RN at all.
        const blog = path.join(dir, `${p}-baseline.log`);
        run(
          'npm',
          ['uninstall', '--no-audit', '--no-fund', PKG.name],
          app,
          blog
        );
        const baseline = BUILD[t.platform](app, blog, t);
        run('npm', ['install', '--no-audit', '--no-fund', tgz], app, blog);
        results.push(
          baseline
            ? { rn, platform: p, status: 'fail', reason: tail(plog), log: plog }
            : {
                rn,
                platform: p,
                status: 'error',
                reason: `a fresh RN ${rn} app does not build here even without the SDK`,
                log: blog,
              }
        );
      }
      // Each iOS linkage builds from scratch, so drop a passed build's output to save disk.
      if (passed && t.platform === 'ios' && !opts.keep)
        fs.rmSync(derivedData(app, t), { recursive: true, force: true });
    }
  } catch (e) {
    if (!(e instanceof CouldNotRun)) throw e;
    for (const t of targets(opts))
      if (!results.some(r => r.platform === t.label))
        results.push({
          rn,
          platform: t.label,
          status: 'error',
          reason: e.message,
          log,
        });
  }
  return { dir, results };
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const work = fs.mkdtempSync(path.join(os.tmpdir(), 'pe-native-compat-'));
  const log = path.join(work, 'setup.log');
  let results = [];
  try {
    const versions = [...new Set(opts.rn.map(resolveVersion))];
    const tgz = opts.package
      ? fs.existsSync(opts.package)
        ? path.resolve(opts.package)
        : opts.package
      : packSdk(work, log);
    console.log(
      `Package: ${tgz}\nReact Native: ${versions.join(', ')}\nBuilds: ${targets(
        opts
      )
        .map(t => t.label)
        .join(', ')}\nWork dir: ${work}\n`
    );
    for (const rn of versions) {
      console.log(`Building on React Native ${rn} …`);
      const r = checkVersion(rn, opts, tgz, work);
      for (const x of r.results)
        console.log(`  ${x.platform}: ${x.status.toUpperCase()}`);
      results = results.concat(r.results);
    }
  } catch (e) {
    if (!(e instanceof CouldNotRun)) throw e;
    console.error(`could not run: ${e.message}`);
    return 2;
  }

  console.log('\nResult');
  for (const r of results)
    console.log(
      `  RN ${r.rn.padEnd(8)} ${r.platform.padEnd(12)} ${r.status.toUpperCase()}`
    );
  for (const r of results.filter(x => x.status !== 'pass')) {
    console.log(
      `\n--- RN ${r.rn} ${r.platform}: ${r.status} (log: ${r.log})\n${r.reason}`
    );
  }
  const failed = results.some(r => r.status === 'fail');
  const errored = results.some(r => r.status === 'error');
  if (!opts.keep && !failed && !errored)
    fs.rmSync(work, { recursive: true, force: true });
  else console.log(`\nApps and logs kept in ${work}`);
  return failed ? 1 : errored ? 2 : 0;
}

try {
  process.exitCode = main();
} catch (e) {
  console.error(e.message);
  process.exitCode = 2;
}
