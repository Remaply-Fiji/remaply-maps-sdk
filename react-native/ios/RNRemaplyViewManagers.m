// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

// The views for React Native's old architecture (0.76–0.81 with newArchEnabled=false). The New
// Architecture uses the Fabric components (RN...ComponentView.mm) instead.
#ifndef RCT_NEW_ARCH_ENABLED
#import <React/RCTUIManager.h>
#import <React/RCTViewManager.h>

#import "RNRemaplySwift.h"

@interface RNRemaplyMapViewManager : RCTViewManager
@end

@implementation RNRemaplyMapViewManager

RCT_EXPORT_MODULE()

- (UIView *)view
{
  return [RNRemaplyMapHostView new];
}

RCT_EXPORT_VIEW_PROPERTY(markersJson, NSString)
RCT_EXPORT_VIEW_PROPERTY(routesJson, NSString)
RCT_EXPORT_VIEW_PROPERTY(areaOutlineId, NSString)
RCT_EXPORT_VIEW_PROPERTY(showsUserLocation, BOOL)
RCT_EXPORT_VIEW_PROPERTY(initialLat, double)
RCT_EXPORT_VIEW_PROPERTY(initialLon, double)
RCT_EXPORT_VIEW_PROPERTY(initialZoom, double)
RCT_EXPORT_VIEW_PROPERTY(insetTop, double)
RCT_EXPORT_VIEW_PROPERTY(insetRight, double)
RCT_EXPORT_VIEW_PROPERTY(insetBottom, double)
RCT_EXPORT_VIEW_PROPERTY(insetLeft, double)
RCT_EXPORT_VIEW_PROPERTY(onMapPress, RCTBubblingEventBlock)
RCT_EXPORT_VIEW_PROPERTY(onMapLongPress, RCTDirectEventBlock)
RCT_EXPORT_VIEW_PROPERTY(onMarkerPress, RCTDirectEventBlock)
RCT_EXPORT_VIEW_PROPERTY(onRoutePress, RCTDirectEventBlock)
RCT_EXPORT_VIEW_PROPERTY(onCameraIdle, RCTDirectEventBlock)
RCT_EXPORT_VIEW_PROPERTY(onUserGesture, RCTDirectEventBlock)

RCT_EXPORT_METHOD(flyTo : (nonnull NSNumber *)reactTag lat : (double)lat lon : (double)lon zoom : (double)zoom)
{
  [self.bridge.uiManager addUIBlock:^(__unused RCTUIManager *manager, NSDictionary<NSNumber *, UIView *> *views) {
    UIView *view = views[reactTag];
    if ([view isKindOfClass:[RNRemaplyMapHostView class]]) {
      [(RNRemaplyMapHostView *)view flyToLat:lat lon:lon zoom:zoom];
    }
  }];
}

RCT_EXPORT_METHOD(fitBounds : (nonnull NSNumber *)reactTag west : (double)west south : (double)south east : (double)
                      east north : (double)north)
{
  [self.bridge.uiManager addUIBlock:^(__unused RCTUIManager *manager, NSDictionary<NSNumber *, UIView *> *views) {
    UIView *view = views[reactTag];
    if ([view isKindOfClass:[RNRemaplyMapHostView class]]) {
      [(RNRemaplyMapHostView *)view fitBoundsWithWest:west south:south east:east north:north];
    }
  }];
}

@end

@interface RNRemaplyNavigationViewManager : RCTViewManager
@end

@implementation RNRemaplyNavigationViewManager

RCT_EXPORT_MODULE()

- (UIView *)view
{
  return [RNRemaplyNavigationHostView new];
}

RCT_EXPORT_VIEW_PROPERTY(profile, NSString)
RCT_EXPORT_VIEW_PROPERTY(simulate, BOOL)
RCT_EXPORT_VIEW_PROPERTY(backgroundNavigation, BOOL)
RCT_EXPORT_VIEW_PROPERTY(tripJson, NSString)
RCT_EXPORT_VIEW_PROPERTY(onExit, RCTDirectEventBlock)
RCT_EXPORT_VIEW_PROPERTY(onArrive, RCTDirectEventBlock)
RCT_EXPORT_VIEW_PROPERTY(onStateChange, RCTDirectEventBlock)

@end
#endif
