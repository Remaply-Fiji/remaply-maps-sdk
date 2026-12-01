// Metro for the sample: it uses @remaply/maps-react-native from ../../react-native (its TypeScript
// source, so changes show without a build), with a single copy of React and React Native.
const path = require('path');
const { getDefaultConfig, mergeConfig } = require('@react-native/metro-config');

const packageRoot = path.resolve(__dirname, '../../react-native');
const escape = (p) => p.replace(/[/\\^$.*+?()[\]{}|]/g, '\\$&');

/** @type {import('@react-native/metro-config').MetroConfig} */
const config = {
  watchFolders: [packageRoot],
  resolver: {
    // The package's "exports" condition that points at src/ instead of lib/.
    unstable_conditionNames: ['remaply-maps-react-native-source', 'require', 'react-native'],
    // The package has its own node_modules (for its tests and build): never take React from there.
    blockList: [
      new RegExp(`${escape(path.join(packageRoot, 'node_modules', 'react'))}/.*`),
      new RegExp(`${escape(path.join(packageRoot, 'node_modules', 'react-native'))}/.*`),
    ],
    extraNodeModules: {
      'react': path.resolve(__dirname, 'node_modules/react'),
      'react-native': path.resolve(__dirname, 'node_modules/react-native'),
    },
    nodeModulesPaths: [path.resolve(__dirname, 'node_modules')],
  },
};

module.exports = mergeConfig(getDefaultConfig(__dirname), config);
