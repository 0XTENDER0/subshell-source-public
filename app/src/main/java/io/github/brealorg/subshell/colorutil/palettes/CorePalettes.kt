/*
 * Copyright 2024 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// Copied from material-color-utilities (github.com/material-foundation/material-color-utilities,
// kotlin/, commit 0f07b6875998); only the package was changed. See third_party/material-color-utilities.
package io.github.brealorg.subshell.colorutil.palettes

/**
 * Comprises foundational palettes to build a color scheme.
 *
 * Generated from a source color, these palettes will then be part of a [DynamicScheme] together
 * with appearance preferences.
 */
data class CorePalettes(
  val primary: TonalPalette,
  val secondary: TonalPalette,
  val tertiary: TonalPalette,
  val neutral: TonalPalette,
  val neutralVariant: TonalPalette,
)
