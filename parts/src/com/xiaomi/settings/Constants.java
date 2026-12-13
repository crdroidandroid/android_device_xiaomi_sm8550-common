/*
 * Copyright (C) 2024 The LineageOS Project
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

package org.lineageos.settings;

public class Constants {

    // AutoHbm
    public static final String KEY_AUTO_HBM = "auto_hbm";
    public static final String KEY_AUTO_HBM_THRESHOLD = "auto_hbm_threshold";
    public static final String KEY_AUTO_HBM_ENABLE_TIME = "auto_hbm_enable_time";
    public static final String KEY_AUTO_HBM_DISABLE_TIME = "auto_hbm_disable_time";
    public static final String KEY_CURRENT_LUX_LEVEL = "current_lux_level";
    public static final String NODE_BRIGHTNESS = "/sys/class/backlight/panel0-backlight/brightness";

    // Edge Rejection
    public static final String KEY_EDGE_REJECTION = "edge_rejection_status";
    public static final String NODE_GRIP_REJECTION = "/sys/class/touch/touch_dev/grip_rejection";
    public static final String KEY_EDGE_REJECTION_LEVEL = "edge_rejection_level";
    public static final String NODE_GRIP_EDGE_SIZE = "/sys/class/touch/touch_dev/grip_edge_size";
    public static final String NODE_GRIP_CORNER_SIZE = "/sys/class/touch/touch_dev/grip_corner_size";
    public static final String NODE_GRIP_ZONES = "/sys/class/touch/touch_dev/grip_zones";
    public static final String NODE_PANEL_ORIENTATION = "/sys/class/touch/touch_dev/panel_orientation";

    // HyperCharge: Boost charging on or off
    public static final String KEY_HYPERCHARGE_STATUS = "hypercharge_status";
}