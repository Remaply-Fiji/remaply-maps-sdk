// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/// <reference path="./codegen-types.d.ts" />
import type { HostComponent, ViewProps } from 'react-native';
import { codegenNativeComponent } from 'react-native';
import type { DirectEventHandler, WithDefault } from 'react-native/Libraries/Types/CodegenTypes';

export interface NativeProps extends ViewProps {
  /**
   * What to navigate, as JSON, read when the view appears:
   * `{destination: {label, location}, origin?: {lat, lon}}` or
   * `{route: Route, waypoints: [{label, location}]}`.
   */
  tripJson: string;
  /** `car`, `motorcycle`, `foot`, `bicycle` or `truck`. */
  profile?: WithDefault<string, 'car'>;
  simulate?: WithDefault<boolean, false>;
  backgroundNavigation?: WithDefault<boolean, true>;
  onExit?: DirectEventHandler<Readonly<{}>>;
  onArrive?: DirectEventHandler<Readonly<{}>>;
  /** The navigation state as JSON (see `NavigationProgress`). */
  onStateChange?: DirectEventHandler<Readonly<{ stateJson: string }>>;
}

export default codegenNativeComponent<NativeProps>(
  'RNRemaplyNavigationView'
) as HostComponent<NativeProps>;
