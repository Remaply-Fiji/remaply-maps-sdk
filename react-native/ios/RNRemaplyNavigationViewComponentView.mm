// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

#ifdef RCT_NEW_ARCH_ENABLED
#import "RNRemaplyNavigationViewComponentView.h"

#import <react/renderer/components/RemaplyMapsSpec/ComponentDescriptors.h>
#import <react/renderer/components/RemaplyMapsSpec/EventEmitters.h>
#import <react/renderer/components/RemaplyMapsSpec/Props.h>
#import <react/renderer/components/RemaplyMapsSpec/RCTComponentViewHelpers.h>

#import "RNRemaplySwift.h"

using namespace facebook::react;

@interface RNRemaplyNavigationViewComponentView () <RCTRNRemaplyNavigationViewViewProtocol>
@end

@implementation RNRemaplyNavigationViewComponentView {
  RNRemaplyNavigationHostView *_host;
}

+ (ComponentDescriptorProvider)componentDescriptorProvider
{
  return concreteComponentDescriptorProvider<RNRemaplyNavigationViewComponentDescriptor>();
}

// A navigation session must never be handed to another view.
+ (BOOL)shouldBeRecycled
{
  return NO;
}

- (instancetype)initWithFrame:(CGRect)frame
{
  if (self = [super initWithFrame:frame]) {
    static const auto defaultProps = std::make_shared<const RNRemaplyNavigationViewProps>();
    _props = defaultProps;
    _host = [RNRemaplyNavigationHostView new];
    __weak __typeof(self) weakSelf = self;
    _host.onExit = ^(NSDictionary *e) {
      if (auto emitter = [weakSelf emitter]) emitter->onExit({});
    };
    _host.onArrive = ^(NSDictionary *e) {
      if (auto emitter = [weakSelf emitter]) emitter->onArrive({});
    };
    _host.onStateChange = ^(NSDictionary *e) {
      if (auto emitter = [weakSelf emitter]) {
        emitter->onStateChange({.stateJson = std::string([e[@"stateJson"] UTF8String] ?: "")});
      }
    };
    self.contentView = _host;
  }
  return self;
}

- (std::shared_ptr<const RNRemaplyNavigationViewEventEmitter>)emitter
{
  return std::static_pointer_cast<const RNRemaplyNavigationViewEventEmitter>(_eventEmitter);
}

- (void)updateProps:(Props::Shared const &)props oldProps:(Props::Shared const &)oldProps
{
  const auto &next = *std::static_pointer_cast<RNRemaplyNavigationViewProps const>(props);
  // Before the trip: setting the trip may start navigation.
  _host.profile = [NSString stringWithUTF8String:next.profile.c_str()];
  _host.simulate = next.simulate;
  _host.backgroundNavigation = next.backgroundNavigation;
  _host.tripJson = [NSString stringWithUTF8String:next.tripJson.c_str()];
  [super updateProps:props oldProps:oldProps];
}

@end

// React Native before 0.77 looks the component up by this function's name.
Class<RCTComponentViewProtocol> RNRemaplyNavigationViewCls(void)
{
  return RNRemaplyNavigationViewComponentView.class;
}
#endif
