// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

// The specs import their codegen types from the deep path, because React Native's codegen before
// 0.80 only understands the plain names (`Double`, `WithDefault`...), not `CodegenTypes.Double`.
// Newer React Native versions no longer publish TypeScript types for that path, so this gives
// TypeScript the same definitions. It is not read by codegen.
declare module 'react-native/Libraries/Types/CodegenTypes' {
  import type { NativeSyntheticEvent } from 'react-native';

  export type BubblingEventHandler<T, PaperName extends string | never = never> = (
    event: NativeSyntheticEvent<T>
  ) => void | Promise<void>;
  export type DirectEventHandler<T, PaperName extends string | never = never> = (
    event: NativeSyntheticEvent<T>
  ) => void | Promise<void>;
  export type Double = number;
  export type Float = number;
  export type Int32 = number;
  export type WithDefault<Type, Value> = Type | null | undefined;
}
