// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

// Copies what the iOS pod needs from the SDK in this repository into the package:
//  - ios/RemaplyMaps/: the RemaplyMaps Swift sources (../ios/Sources/RemaplyMaps), which the pod
//    compiles, as React Native apps install native code with CocoaPods, not SwiftPM;
//  - ios/remaply-core.json: the RemaplyCore.xcframework version and SHA-256 from ../Package.swift,
//    which the podspec downloads and checks.
// Runs before `npm pack` / `npm publish` (prepack), and by hand while developing (`npm run sync-native`).

const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const repo = path.resolve(root, '..');
const sources = path.join(repo, 'ios', 'Sources', 'RemaplyMaps');
const target = path.join(root, 'ios', 'RemaplyMaps');

if (!fs.existsSync(sources)) {
  console.error(`sync-native: ${sources} not found. Run it from the remaply-maps-sdk repository.`);
  process.exit(1);
}

fs.rmSync(target, { recursive: true, force: true });
fs.cpSync(sources, target, { recursive: true });

const packageSwift = fs.readFileSync(path.join(repo, 'Package.swift'), 'utf8');
const version = /^let coreVersion = "([^"]+)"/m.exec(packageSwift)?.[1];
const checksum = /^let coreChecksum = "([0-9a-f]{64})"/m.exec(packageSwift)?.[1];
if (!version || !checksum) {
  console.error('sync-native: coreVersion or coreChecksum not found in Package.swift.');
  process.exit(1);
}
fs.writeFileSync(
  path.join(root, 'ios', 'remaply-core.json'),
  JSON.stringify({ version, checksum }, null, 2) + '\n'
);

console.log(`sync-native: ios/RemaplyMaps from ios/Sources/RemaplyMaps; RemaplyCore ${version}`);
