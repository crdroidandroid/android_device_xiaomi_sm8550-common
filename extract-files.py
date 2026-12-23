#!/usr/bin/env -S PYTHONPATH=../../../tools/extract-utils python3
#
# SPDX-FileCopyrightText: 2024 The LineageOS Project
# SPDX-License-Identifier: Apache-2.0
#

from extract_utils.file import File
from extract_utils.fixups_blob import (
    BlobFixupCtx,
    blob_fixup,
    blob_fixups_user_type,
)
from extract_utils.fixups_lib import (
    lib_fixup_remove,
    lib_fixup_remove_arch_suffix,
    lib_fixup_vendorcompat,
    lib_fixups_user_type,
    libs_clang_rt_ubsan,
    libs_proto_3_9_1,
)
from extract_utils.main import (
    ExtractUtils,
    ExtractUtilsModule,
)

A64_BL = 0x94000000
A64_NOP = 0xD503201F


def a64_b(src: int, dst: int, op: int = 0x14000000) -> int:
    return op | (((dst - src) >> 2) & 0x3FFFFFF)


def blob_fixup_elf_patch(ctx, file, file_path, patches, **kwargs):
    # Replace instruction words at virtual addresses, checking the original code
    import struct

    with open(file_path, 'rb') as f:
        data = bytearray(f.read())
    phoff = struct.unpack_from('<Q', data, 0x20)[0]
    phentsize, phnum = struct.unpack_from('<HH', data, 0x36)
    loads = []
    for i in range(phnum):
        p = phoff + i * phentsize
        p_type, _, p_offset, p_vaddr = struct.unpack_from('<IIQQ', data, p)
        p_filesz = struct.unpack_from('<Q', data, p + 32)[0]
        if p_type == 1:
            loads.append((p_offset, p_vaddr, p_filesz))
    for vaddr, old, new in patches:
        off = next(o + vaddr - v for (o, v, sz) in loads if v <= vaddr < v + sz)
        cur = list(struct.unpack_from(f'<{len(old)}I', data, off))
        assert cur == old, f'{file_path}: unexpected code at {vaddr:#x}'
        struct.pack_into(f'<{len(new)}I', data, off, *new)
    with open(file_path, 'wb') as f:
        f.write(data)


# Dolby Codec2 service: main() does `new utils::ComponentStore(...)` with the
# object size of the stock libcodec2_hidl@1.0 it was built against (0x108),
# but the constructor comes from our libcodec2_hidl@1.0, where the class is
# 0x120 (its virtual RefBase base sits at 0x110 instead of 0xf8). The
# constructor writes past the allocation and the service crashes on every
# boot, either in main() or later in listComponents(). Allocate 0x200: room
# for our layout plus headroom; nothing else in main() depends on the size.
DOLBY_C2_STORE_ALLOC_PATCHES = [
    (0x1120, [0x52802100], [0x52804000]),  # mov w0, #0x108 -> mov w0, #0x200
]

# Dolby Vision Codec2 service: same `new utils::ComponentStore(...)` sizing
# problem as the audio service above, at a different address.
DOLBYCODEC2_STORE_ALLOC_PATCHES = [
    (0x1150, [0x52802100], [0x52804000]),  # mov w0, #0x108 -> mov w0, #0x200
]

# Dolby Vision components (and libDecoderProcessor) also subclass AHandler with
# its Android 13 layout, which ends at 0x60 where they keep their own fields.
# Our libstagefright_foundation has a Mutex there (frameworks/av 9aacf19579),
# so AHandler::deliverMessage() blocks forever and no frame is ever decoded.
# They are relinked against libstagefright_foundation-v33 below.
#
# Dolby Vision components allocate `new GraphicBuffer` with the size of the
# Android 13 class (0x100); our libui GraphicBuffer is 0xd30, so its
# constructor writes past the allocation. Allocate 0x1000 instead.
DOLBY_VISION_DEC_GRAPHICBUFFER_PATCHES = [
    (0xF034, [0x52802000], [0x52820000]),  # mov w0, #0x100 -> mov w0, #0x1000
]
DOLBY_VISION_SEC_DEC_GRAPHICBUFFER_PATCHES = [
    (0xF044, [0x52802000], [0x52820000]),  # mov w0, #0x100 -> mov w0, #0x1000
]
DOLBY_VISION_ENC_GRAPHICBUFFER_PATCHES = [
    (0xE848, [0x52802000], [0x52820000]),  # mov w0, #0x100 -> mov w0, #0x1000
]

# Face unlock: stock (Android 13) libcamera2ndk_vendor, needed by mifaced
NDK_STOP_LOOPER_UNLOCK_PATCHES = [
    # CameraDevice::stopLooperAndDisconnect() holds mDeviceLock across
    # mCbLooper->stop(), while ~ACameraCaptureSession() on the looper thread
    # needs that lock, so ACameraDevice_close() can deadlock and leave the
    # camera streaming. Drop the lock around stop() as AOSP did in
    # "camera ndk: Fix deadlock when ~ACameraCaptureSession and
    # stopLooperAndDisconnect() race" (b/435733282). The CFI check on the
    # looper's vtable makes room: unlock, stop, lock.
    (0x1539C, [
        0xD297A740,                     # mov x0, #0xbd3a
        0xF2B8AC20,                     # movk x0, #0xc561, lsl #16
        0xF2CBCD80,                     # movk x0, #0x5e6c, lsl #32
        0xF94002C1,                     # ldr x1, [x22]
        0xF2F02160,                     # movk x0, #0x810b, lsl #48
        a64_b(0x153B0, 0x4CA00, A64_BL),  # bl __cfi_slowpath
        0xAA1603E0,                     # mov x0, x22
        a64_b(0x153B8, 0x4CEE0, A64_BL),  # bl ALooper::stop
    ], [
        0xAA1303E0,                     # mov x0, x19 (&mDeviceLock)
        a64_b(0x153A0, 0x4D000, A64_BL),  # bl pthread_mutex_unlock
        0xAA1603E0,                     # mov x0, x22 (mCbLooper)
        a64_b(0x153A8, 0x4CEE0, A64_BL),  # bl ALooper::stop
        0xAA1303E0,                     # mov x0, x19
        a64_b(0x153B0, 0x4CFD0, A64_BL),  # bl pthread_mutex_lock
        A64_NOP,
        A64_NOP,
    ]),
]

# Face unlock: stock face AIDL HAL, onFeaturesRetrieved() callback from mifaced
FACE_FEATURES_DROP_DIVERSE_POSES_PATCHES = [
    # The framework enrolls with Feature.REQUIRE_DIVERSE_POSES unless Settings
    # disables it, mifaced stores it and reports it back from getFeatures(), and
    # FaceGetFeatureClient.onFeatureGet() sizes its arrays for REQUIRE_ATTENTION
    # only, so the extra feature throws ArrayIndexOutOfBoundsException and kills
    # system_server when Face unlock settings are opened. Disabling attention
    # makes mifaced report 3, which the framework rejects as well. Keep only
    # REQUIRE_ATTENTION while copying the list for the framework: x28 (the clamp
    # constant for values >= 3) becomes the write index and the debug log of the
    # list makes room to set the vector's end to the number of features kept.
    (0xB158, [0x5280005C], [0x2A1F03FC]),            # mov w28, #2 -> mov w28, wzr
    (0xB1A4, [0x71000D3F, 0x1A9C3129, 0x38396949], [
        0x7100013F,                                  # cmp w9, #0 (REQUIRE_ATTENTION)
        0x383C6949,                                  # strb w9, [x10, x28]
        0x9A9C179C,                                  # cinc x28, x28, eq
    ]),
    (0xB228, [
        0x385E03A8, 0x90FFFFC1, 0xF85F03A9, 0x90FFFFC2, 0x910E5021,
        0x910C6042, 0x7200011F, 0x52800060, 0x9A890303, 0x94000369,
    ], [
        0xF85C83A8,                                  # ldur x8, [x29, #-0x38] (begin)
        0x8B1C0108,                                  # add x8, x8, x28
        0xF81D03A8,                                  # stur x8, [x29, #-0x30] (end)
    ] + [A64_NOP] * 7),
]

namespace_imports = [
    'device/xiaomi/sm8550-common',
    'hardware/qcom-caf/wlan',
    'hardware/qcom-caf/sm8550',
    'hardware/xiaomi',
    'vendor/qcom/opensource/commonsys/display',
    'vendor/qcom/opensource/commonsys-intf/display',
    'vendor/qcom/opensource/dataservices',
]

def lib_fixup_vendor_suffix(lib: str, partition: str, *args, **kwargs):
    return f'{lib}-{partition}' if partition == 'vendor' else None


lib_fixups: lib_fixups_user_type = {
    libs_clang_rt_ubsan: lib_fixup_remove_arch_suffix,
    libs_proto_3_9_1: lib_fixup_vendorcompat,
    (
        'vendor.qti.hardware.wifidisplaysession@1.0',
        'vendor.qti.imsrtpservice@3.0',
        'vendor.qti.imsrtpservice@3.1',
        'vendor.qti.diaghal@1.0',
    ): lib_fixup_vendor_suffix,
    (
        'audio.primary.kalama',
        'libar-acdb',
        'libar-gsl',
        'libagmclient',
        'liblx-osal',
        'libagmmixer',
        'libats',
        'libpalclient',
        'vendor.qti.hardware.AGMIPC@1.0-impl',
    ): lib_fixup_remove,
}

blob_fixups: blob_fixups_user_type = {
    'odm/bin/hw/android.hardware.biometrics.face-aidl-service': blob_fixup()
        .call(blob_fixup_elf_patch, FACE_FEATURES_DROP_DIVERSE_POSES_PATCHES),
    'odm/lib64/libcamera2ndk_vendor-v33.so': blob_fixup()
        .call(blob_fixup_elf_patch, NDK_STOP_LOOPER_UNLOCK_PATCHES)
        .replace_needed('libstagefright_foundation.so', 'libstagefright_foundation-v33.so'),
    (
        'odm/bin/mifaced@1.0',
        'odm/lib64/libmiface.so',
    ): blob_fixup()
        .replace_needed('libcamera2ndk_vendor.so', 'libcamera2ndk_vendor-v33.so'),
    'system/framework/WfdCommon.jar': blob_fixup()
        .apktool_patch('blob-patches/WfdCommon.patch'),
    'system_ext/lib64/libwfdservice.so': blob_fixup()
        .replace_needed('android.media.audio.common.types-V4-cpp.so', 'android.media.audio.common.types-V5-cpp.so'),
    'vendor/etc/public.libraries.txt': blob_fixup()
        .regex_replace('libqti-perfd-client.so\n', ''),
    'system_ext/lib64/vendor.qti.hardware.qccsyshal@1.2-halimpl.so' : blob_fixup()
        .replace_needed('libprotobuf-cpp-full.so', 'libprotobuf-cpp-full-21.7.so'),
    ('vendor/bin/hw/android.hardware.security.keymint-service-qti',
     'vendor/lib64/libqtikeymint.so') : blob_fixup()
        .add_needed('android.hardware.security.rkp-V3-ndk.so'),
    'vendor/etc/seccomp_policy/qwesd@2.0.policy' : blob_fixup()
        .add_line_if_missing('pipe2: 1'),
    (
        'odm/lib64/libaudioroute_ext.so',
        'vendor/lib64/libar-pal.so',
    ): blob_fixup()
        .replace_needed(
            'libaudioroute.so',
            'libaudioroute-v34.so',
        ),
    (
        'vendor/lib64/hw/audio.primary.kalama.so',
        'vendor/lib64/libDecoderProcessor.so',
        'vendor/lib64/libcodec2_soft_ac4dec.so',
        'vendor/lib64/libcodec2_soft_ddpdec.so',
        'vendor/lib64/libdlbdsservice.so',
        'vendor/lib64/libdlbpreg.so',
        'vendor/lib64/libqc2audio_hwaudiocodec.so',
        'vendor/lib64/libswspatializer_ext.so',
        'vendor/lib64/soundfx/libdlbvol.so',
        'vendor/lib64/soundfx/libhwdap.so',
        'vendor/lib64/soundfx/libmisoundfx.so',
        'vendor/lib64/soundfx/libswspatializer.so',
    ): blob_fixup()
        .replace_needed(
            'libstagefright_foundation.so',
            'libstagefright_foundation-v33.so',
        ),
    'vendor/lib64/libqcodec2_core.so' : blob_fixup()
        .add_needed('libcodec2_shim.so'),
    'vendor/lib64/vendor.libdpmframework.so': blob_fixup()
        .add_needed('libhidlbase_shim.so'),
    (
        'vendor/lib64/libqms_xiaomi.so',
    ): blob_fixup()
        .add_needed('libbinder_shim.so'),
    (
        'vendor/etc/media_codecs_kalama_vendor.xml',
    ): blob_fixup()
        .regex_replace('.+media_codecs_(google_audio|google_c2|google_telephony|vendor_audio).+\n', ''),
    (
        'vendor/etc/media_codecs_kalama_vendor_without_dvenc.xml',
    ): blob_fixup()
        .regex_replace(r'\s*<MediaCodec\b[^>]*name=\"c2\.dolby\.[^>]*>[\s\S]*?<\/MediaCodec>', ''),
    (
        'vendor/etc/media_codecs_kalama.xml',
    ): blob_fixup()
        .regex_replace('.+media_codecs_(google_audio|google_c2|google_telephony|vendor_audio).+\n', '')
        .regex_replace(r'(\n( *)<Include href="media_codecs_dolby_audio.xml" />)',
                       r'\1\n\2<Include href="media_codecs_dolby_vision.xml" />'),
    'vendor/bin/hw/vendor.dolby.media.c2@1.0-service': blob_fixup()
        .call(blob_fixup_elf_patch, DOLBY_C2_STORE_ALLOC_PATCHES),
    'vendor/bin/hw/dolbycodec2': blob_fixup()
        .call(blob_fixup_elf_patch, DOLBYCODEC2_STORE_ALLOC_PATCHES),
    'vendor/lib64/c2.dolby.client.so': blob_fixup()
        .add_needed('libcodec2_shim.so'),
    'vendor/lib64/c2.dolby.hevc.dec.so': blob_fixup()
        .call(blob_fixup_elf_patch, DOLBY_VISION_DEC_GRAPHICBUFFER_PATCHES)
        .replace_needed('libstagefright_foundation.so', 'libstagefright_foundation-v33.so'),
    'vendor/lib64/c2.dolby.hevc.enc.so': blob_fixup()
        .call(blob_fixup_elf_patch, DOLBY_VISION_ENC_GRAPHICBUFFER_PATCHES)
        .replace_needed('libstagefright_foundation.so', 'libstagefright_foundation-v33.so'),
    'vendor/lib64/c2.dolby.hevc.sec.dec.so': blob_fixup()
        .call(blob_fixup_elf_patch, DOLBY_VISION_SEC_DEC_GRAPHICBUFFER_PATCHES)
        .replace_needed('libstagefright_foundation.so', 'libstagefright_foundation-v33.so'),
    (
        'vendor/bin/hw/android.hardware.contexthub-service.qmi',
        'vendor/lib64/libstfactory-vendor.so',
        'odm/lib64/nfc_nci.nqx.default.hw.so'
    ): blob_fixup()
        .add_needed('libbase_shim.so'),
    (
        'vendor/bin/hw/vendor.qti.media.c2@1.0-service',
        'vendor/bin/hw/vendor.qti.media.c2audio@1.0-service'
    ): blob_fixup()
        .sig_replace('00 21 80 52', '00 24 80 52'),
    (
        'vendor/bin/init.kernel.post_boot-kalama.sh'
    ): blob_fixup()
        .regex_replace('echo 0-3 > /dev/cpuset/system-background/cpus', 'echo 0-2 > /dev/cpuset/system-background/cpus'),
    (
        'vendor/bin/poweropt-service',
        'vendor/lib64/libaodoptfeature.so',
        'vendor/lib64/libdpps.so',
        'vendor/lib64/libpowercore.so',
        'vendor/lib64/libpsmoptfeature.so',
        'vendor/lib64/libsnapdragoncolor-manager.so',
        'vendor/lib64/libstandbyfeature.so',
        'vendor/lib64/libvideooptfeature.so',
        'vendor/lib64/libaudiocloudctrl.so',
    ): blob_fixup()
        .replace_needed('libtinyxml2.so', 'libtinyxml2-v34.so'),
    'vendor/etc/init/hw/init.batterysecret.rc' : blob_fixup()
        .regex_replace('group system system wakelock', 'group system system usb wakelock'),
}  # fmt: skip

module = ExtractUtilsModule(
    'sm8550-common',
    'xiaomi',
    blob_fixups=blob_fixups,
    lib_fixups=lib_fixups,
    namespace_imports=namespace_imports,
    check_elf=True,
)

if __name__ == '__main__':
    utils = ExtractUtils.device(module)
    utils.run()
