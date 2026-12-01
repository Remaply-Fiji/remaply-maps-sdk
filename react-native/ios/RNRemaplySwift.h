// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

// The pod's Swift classes, for its Objective-C++ files. The header's path depends on whether the
// app links pods as frameworks.
#if __has_include(<RemaplyMapsReactNative/RemaplyMapsReactNative-Swift.h>)
#import <RemaplyMapsReactNative/RemaplyMapsReactNative-Swift.h>
#else
#import "RemaplyMapsReactNative-Swift.h"
#endif
