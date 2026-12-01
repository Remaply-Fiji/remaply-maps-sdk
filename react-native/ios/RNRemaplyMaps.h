// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

#import <Foundation/Foundation.h>

#ifdef RCT_NEW_ARCH_ENABLED
#import <RemaplyMapsSpec/RemaplyMapsSpec.h>

@interface RNRemaplyMaps : NSObject <NativeRemaplyMapsSpec>
#else
#import <React/RCTBridgeModule.h>

@interface RNRemaplyMaps : NSObject <RCTBridgeModule>
#endif
@end
