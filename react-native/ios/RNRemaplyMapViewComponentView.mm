// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

#ifdef RCT_NEW_ARCH_ENABLED
#import "RNRemaplyMapViewComponentView.h"

#import <react/renderer/components/RemaplyMapsSpec/ComponentDescriptors.h>
#import <react/renderer/components/RemaplyMapsSpec/EventEmitters.h>
#import <react/renderer/components/RemaplyMapsSpec/Props.h>
#import <react/renderer/components/RemaplyMapsSpec/RCTComponentViewHelpers.h>

#import "RNRemaplySwift.h"

using namespace facebook::react;

@interface RNRemaplyMapViewComponentView () <RCTRNRemaplyMapViewViewProtocol>
@end

static NSString *RNRemaplyString(const std::string &value)
{
  return [NSString stringWithUTF8String:value.c_str()];
}

static double RNRemaplyNumber(NSDictionary *event, NSString *key)
{
  return [event[key] doubleValue];
}

@implementation RNRemaplyMapViewComponentView {
  RNRemaplyMapHostView *_host;
}

+ (ComponentDescriptorProvider)componentDescriptorProvider
{
  return concreteComponentDescriptorProvider<RNRemaplyMapViewComponentDescriptor>();
}

// The map keeps its state (camera, loaded style); a recycled one would show another map's.
+ (BOOL)shouldBeRecycled
{
  return NO;
}

- (instancetype)initWithFrame:(CGRect)frame
{
  if (self = [super initWithFrame:frame]) {
    static const auto defaultProps = std::make_shared<const RNRemaplyMapViewProps>();
    _props = defaultProps;
    _host = [RNRemaplyMapHostView new];
    [self wireEvents];
    self.contentView = _host;
  }
  return self;
}

- (std::shared_ptr<const RNRemaplyMapViewEventEmitter>)emitter
{
  return std::static_pointer_cast<const RNRemaplyMapViewEventEmitter>(_eventEmitter);
}

- (void)wireEvents
{
  __weak __typeof(self) weakSelf = self;
  _host.onMapPress = ^(NSDictionary *e) {
    if (auto emitter = [weakSelf emitter]) {
      emitter->onMapPress({.lat = RNRemaplyNumber(e, @"lat"), .lon = RNRemaplyNumber(e, @"lon")});
    }
  };
  _host.onMapLongPress = ^(NSDictionary *e) {
    if (auto emitter = [weakSelf emitter]) {
      emitter->onMapLongPress({.lat = RNRemaplyNumber(e, @"lat"), .lon = RNRemaplyNumber(e, @"lon")});
    }
  };
  _host.onMarkerPress = ^(NSDictionary *e) {
    if (auto emitter = [weakSelf emitter]) {
      emitter->onMarkerPress({.id = std::string([e[@"id"] UTF8String] ?: "")});
    }
  };
  _host.onRoutePress = ^(NSDictionary *e) {
    if (auto emitter = [weakSelf emitter]) {
      emitter->onRoutePress({.id = std::string([e[@"id"] UTF8String] ?: "")});
    }
  };
  _host.onCameraIdle = ^(NSDictionary *e) {
    if (auto emitter = [weakSelf emitter]) {
      emitter->onCameraIdle({
          .lat = RNRemaplyNumber(e, @"lat"),
          .lon = RNRemaplyNumber(e, @"lon"),
          .zoom = RNRemaplyNumber(e, @"zoom"),
          .bearing = RNRemaplyNumber(e, @"bearing"),
          .pitch = RNRemaplyNumber(e, @"pitch"),
      });
    }
  };
  _host.onUserGesture = ^(NSDictionary *e) {
    if (auto emitter = [weakSelf emitter]) {
      emitter->onUserGesture({});
    }
  };
}

- (void)updateProps:(Props::Shared const &)props oldProps:(Props::Shared const &)oldProps
{
  const auto &previous = *std::static_pointer_cast<RNRemaplyMapViewProps const>(_props);
  const auto &next = *std::static_pointer_cast<RNRemaplyMapViewProps const>(props);

  if (previous.markersJson != next.markersJson) {
    _host.markersJson = RNRemaplyString(next.markersJson);
  }
  if (previous.routesJson != next.routesJson) {
    _host.routesJson = RNRemaplyString(next.routesJson);
  }
  if (previous.areaOutlineId != next.areaOutlineId) {
    _host.areaOutlineId = RNRemaplyString(next.areaOutlineId);
  }
  _host.showsUserLocation = next.showsUserLocation;
  _host.initialLat = next.initialLat;
  _host.initialLon = next.initialLon;
  _host.initialZoom = next.initialZoom;
  if (previous.insetTop != next.insetTop) _host.insetTop = next.insetTop;
  if (previous.insetRight != next.insetRight) _host.insetRight = next.insetRight;
  if (previous.insetBottom != next.insetBottom) _host.insetBottom = next.insetBottom;
  if (previous.insetLeft != next.insetLeft) _host.insetLeft = next.insetLeft;

  [super updateProps:props oldProps:oldProps];
}

- (void)handleCommand:(const NSString *)commandName args:(const NSArray *)args
{
  RCTRNRemaplyMapViewHandleCommand(self, commandName, args);
}

- (void)flyTo:(double)lat lon:(double)lon zoom:(double)zoom
{
  [_host flyToLat:lat lon:lon zoom:zoom];
}

- (void)fitBounds:(double)west south:(double)south east:(double)east north:(double)north
{
  [_host fitBoundsWithWest:west south:south east:east north:north];
}

@end

// React Native before 0.77 looks the component up by this function's name.
Class<RCTComponentViewProtocol> RNRemaplyMapViewCls(void)
{
  return RNRemaplyMapViewComponentView.class;
}
#endif
