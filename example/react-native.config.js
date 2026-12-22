const path = require('path');
const pkg = require('../package.json');

module.exports = {
  project: {
    ios: {
      // CI runs `pod install` in its own step. Installing again through the
      // CLI would use the Gemfile.lock's Bundler 1.17.2, which does not run
      // on Ruby 3.4.
      automaticPodsInstallation: process.env.CI !== 'true',
    },
  },
  dependencies: {
    [pkg.name]: {
      root: path.join(__dirname, '..'),
      platforms: {
        // Codegen script incorrectly fails without this
        // So we explicitly specify the platforms with empty object
        ios: {},
        android: {},
      },
    },
  },
};
