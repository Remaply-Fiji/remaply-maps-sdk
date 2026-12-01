# Copyright 2026 Remaply
# SPDX-License-Identifier: Apache-2.0
#
# The iOS side of @remaply/maps-react-native. React Native apps install native code with CocoaPods,
# while the SDK ships as a Swift package, so this pod builds the SDK itself:
#  - the RemaplyMaps Swift sources, copied into the npm package (ios/RemaplyMaps, see
#    scripts/sync-native.js);
#  - RemaplyCore.xcframework (the shared Kotlin core), downloaded from the SDK's GitHub release on
#    the first `pod install` and checked against the SHA-256 that Package.swift has;
#  - MapLibre from its own pod.
# Nothing is published to CocoaPods trunk and apps add nothing to their Podfile.

require "json"
require "digest"
require "fileutils"
require "tmpdir"

package = JSON.parse(File.read(File.join(__dir__, "package.json")))

module RemaplyCoreFramework
  # vendor/RemaplyCore.xcframework, for the version in ios/remaply-core.json. When the package is
  # used from the SDK repository and scripts/build-xcframework.sh has built the core
  # (ios/Frameworks), that copy is used instead, as Package.swift does. Outside ios/, so the
  # framework's headers are not taken for the pod's sources.
  def self.prepare(root)
    # The real path: apps reach the package through a node_modules symlink in development.
    root = File.realpath(root)
    vendor = File.join(root, "vendor")
    framework = File.join(vendor, "RemaplyCore.xcframework")
    stamp = File.join(vendor, "version")
    local = File.expand_path(File.join(root, "..", "ios", "Frameworks", "RemaplyCore.xcframework"))

    if Dir.exist?(local)
      FileUtils.rm_rf(vendor)
      FileUtils.mkdir_p(vendor)
      FileUtils.cp_r(local, vendor)
      File.write(stamp, "local")
      return
    end

    core = JSON.parse(File.read(File.join(root, "ios", "remaply-core.json")))
    version = core.fetch("version")
    checksum = core.fetch("checksum")
    return if Dir.exist?(framework) && File.exist?(stamp) && File.read(stamp).strip == version

    url = "https://github.com/Remaply-Fiji/remaply-maps-sdk/releases/download/#{version}/RemaplyCore.xcframework.zip"
    Pod::UI.puts "[RemaplyMaps] Downloading RemaplyCore #{version}"
    Dir.mktmpdir do |tmp|
      zip = File.join(tmp, "RemaplyCore.xcframework.zip")
      unless system("curl", "--fail", "--silent", "--show-error", "--location", "--retry", "3", "--output", zip, url)
        raise "[RemaplyMaps] Could not download #{url}"
      end
      actual = Digest::SHA256.file(zip).hexdigest
      if actual != checksum
        raise "[RemaplyMaps] RemaplyCore.xcframework.zip has SHA-256 #{actual}, expected #{checksum}. Not using it."
      end
      unless system("unzip", "-q", "-o", zip, "-d", tmp)
        raise "[RemaplyMaps] Could not unzip #{zip}"
      end
      FileUtils.rm_rf(vendor)
      FileUtils.mkdir_p(vendor)
      FileUtils.mv(File.join(tmp, "RemaplyCore.xcframework"), framework)
      File.write(stamp, version)
    end
  end
end

RemaplyCoreFramework.prepare(__dir__)

Pod::Spec.new do |s|
  s.name         = "RemaplyMapsReactNative"
  s.version      = package["version"]
  s.summary      = package["description"]
  s.homepage     = package["homepage"]
  s.license      = { :type => package["license"] }
  s.authors      = package["author"]
  s.source       = { :git => "https://github.com/Remaply-Fiji/remaply-maps-sdk.git", :tag => "react-native-#{s.version}" }

  # The SDK needs iOS 16.
  s.platforms    = { :ios => "16.0" }
  s.swift_version = "5.9"

  s.source_files = "ios/**/*.{h,m,mm,swift}"
  s.private_header_files = "ios/**/*.h"
  s.vendored_frameworks = "vendor/RemaplyCore.xcframework"
  # What the SDK collects, for the app's privacy report.
  s.resource_bundles = { "RemaplyMapsPrivacy" => ["ios/RemaplyMaps/PrivacyInfo.xcprivacy"] }

  s.dependency "MapLibre", "~> 7.0"

  install_modules_dependencies(s)
end
