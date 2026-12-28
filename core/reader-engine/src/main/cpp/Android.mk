ASFARA_CPP_DIR := $(call my-dir)
LOCAL_PATH := $(ASFARA_CPP_DIR)

ifndef OPENREADERA_ROOT
OPENREADERA_ROOT := $(ASFARA_CPP_DIR)/../../../../../third_party/OpenReadEra
endif

# Include required static library modules from OpenReadEra (excluding unused formats).
include $(OPENREADERA_ROOT)/orebridge/Android.mk
include $(OPENREADERA_ROOT)/orecrop/Android.mk
include $(OPENREADERA_ROOT)/freetype/Android.mk
include $(OPENREADERA_ROOT)/jpeg-turbo/Android.mk
include $(OPENREADERA_ROOT)/erapdf/jbig2dec/Android.mk
include $(OPENREADERA_ROOT)/erapdf/openjpeg/Android.mk

# Build extended erapdf executable with annotation CRUD, Arabic FreeText shaping & incremental save.
LOCAL_PATH := $(ASFARA_CPP_DIR)
include $(CLEAR_VARS)

ERAPDF_DIR := $(OPENREADERA_ROOT)/erapdf/erapdf
LOCAL_MODULE := erapdf
LOCAL_STATIC_LIBRARIES := orebridge orecrop libfreetype2 jpeg-turbo jbig2dec openjpeg
LOCAL_LDLIBS := -lz -llog -lm
LOCAL_LDFLAGS := -Wl,-z,max-page-size=16384 -pie -fPIE

LOCAL_CPPFLAGS := $(APP_CPPFLAGS) -fPIE
LOCAL_CFLAGS := $(APP_CFLAGS) -DAA_BITS=8 -DNDEBUG -fPIE

LOCAL_C_INCLUDES := \
	$(OPENREADERA_ROOT)/orebridge/include \
	$(OPENREADERA_ROOT)/orecrop/include \
	$(OPENREADERA_ROOT)/freetype/include \
	$(OPENREADERA_ROOT)/freetype/include/freetype \
	$(OPENREADERA_ROOT)/jpeg-turbo/jpeg-turbo/include \
	$(OPENREADERA_ROOT)/erapdf/jbig2dec/include \
	$(OPENREADERA_ROOT)/erapdf/openjpeg/openjpeg/include \
	$(ERAPDF_DIR) \
	$(ERAPDF_DIR)/include \
	$(ERAPDF_DIR)/generated \
	$(ASFARA_CPP_DIR)

LOCAL_SRC_FILES := \
	ArabicShaper.cpp \
	EraPdfAnnotations.cpp \
	$(ERAPDF_DIR)/EraPdfMain.cpp \
	$(ERAPDF_DIR)/EraPdfBridge.cpp \
	$(ERAPDF_DIR)/MuPdfLinks.cpp \
	$(ERAPDF_DIR)/MuPdfOutline.cpp \
	$(ERAPDF_DIR)/MuPdfText.cpp \
	$(ERAPDF_DIR)/MuPdfConfig.cpp \
	$(ERAPDF_DIR)/MuPdfSearch.cpp \
	$(ERAPDF_DIR)/EraPdfReflow.cpp \
	$(ERAPDF_DIR)/EraPdfReflowText.cpp \
	$(ERAPDF_DIR)/EraPdfTTS.cpp

LOCAL_SRC_FILES += \
	$(ERAPDF_DIR)/pdf/js/pdf-js-none.c \
	$(ERAPDF_DIR)/pdf/pdf-annot.c \
	$(ERAPDF_DIR)/pdf/pdf-annot-edit.c \
	$(ERAPDF_DIR)/pdf/pdf-appearance.c \
	$(ERAPDF_DIR)/pdf/pdf-clean-file.c \
	$(ERAPDF_DIR)/pdf/pdf-clean.c \
	$(ERAPDF_DIR)/pdf/pdf-cmap.c \
	$(ERAPDF_DIR)/pdf/pdf-cmap-load.c \
	$(ERAPDF_DIR)/pdf/pdf-cmap-parse.c \
	$(ERAPDF_DIR)/pdf/pdf-cmap-table.c \
	$(ERAPDF_DIR)/pdf/pdf-colorspace.c \
	$(ERAPDF_DIR)/pdf/pdf-crypt.c \
	$(ERAPDF_DIR)/pdf/pdf-device.c \
	$(ERAPDF_DIR)/pdf/pdf-encoding.c \
	$(ERAPDF_DIR)/pdf/pdf-event.c \
	$(ERAPDF_DIR)/pdf/pdf-field.c \
	$(ERAPDF_DIR)/pdf/pdf-font.c \
	$(ERAPDF_DIR)/pdf/pdf-fontfile.c \
	$(ERAPDF_DIR)/pdf/pdf-form.c \
	$(ERAPDF_DIR)/pdf/pdf-function.c \
	$(ERAPDF_DIR)/pdf/pdf-image.c \
	$(ERAPDF_DIR)/pdf/pdf-interpret.c \
	$(ERAPDF_DIR)/pdf/pdf-lex.c \
	$(ERAPDF_DIR)/pdf/pdf-metrics.c \
	$(ERAPDF_DIR)/pdf/pdf-nametree.c \
	$(ERAPDF_DIR)/pdf/pdf-object.c \
	$(ERAPDF_DIR)/pdf/pdf-op-buffer.c \
	$(ERAPDF_DIR)/pdf/pdf-op-filter.c \
	$(ERAPDF_DIR)/pdf/pdf-op-run.c \
	$(ERAPDF_DIR)/pdf/pdf-outline.c \
	$(ERAPDF_DIR)/pdf/pdf-page.c \
	$(ERAPDF_DIR)/pdf/pdf-parse.c \
	$(ERAPDF_DIR)/pdf/pdf-pattern.c \
	$(ERAPDF_DIR)/pdf/pdf-pkcs7.c \
	$(ERAPDF_DIR)/pdf/pdf-run.c \
	$(ERAPDF_DIR)/pdf/pdf-repair.c \
	$(ERAPDF_DIR)/pdf/pdf-shade.c \
	$(ERAPDF_DIR)/pdf/pdf-store.c \
	$(ERAPDF_DIR)/pdf/pdf-stream.c \
	$(ERAPDF_DIR)/pdf/pdf-type3.c \
	$(ERAPDF_DIR)/pdf/pdf-unicode.c \
	$(ERAPDF_DIR)/pdf/pdf-write.c \
	$(ERAPDF_DIR)/pdf/pdf-xobject.c \
	$(ERAPDF_DIR)/pdf/pdf-xref.c

LOCAL_SRC_FILES += \
	$(ERAPDF_DIR)/xps/xps-common.c \
	$(ERAPDF_DIR)/xps/xps-doc.c \
	$(ERAPDF_DIR)/xps/xps-glyphs.c \
	$(ERAPDF_DIR)/xps/xps-gradient.c \
	$(ERAPDF_DIR)/xps/xps-image.c \
	$(ERAPDF_DIR)/xps/xps-outline.c \
	$(ERAPDF_DIR)/xps/xps-path.c \
	$(ERAPDF_DIR)/xps/xps-resource.c \
	$(ERAPDF_DIR)/xps/xps-tile.c \
	$(ERAPDF_DIR)/xps/xps-util.c \
	$(ERAPDF_DIR)/xps/xps-zip.c

LOCAL_SRC_FILES += \
	$(ERAPDF_DIR)/fitz/bbox-device.c \
	$(ERAPDF_DIR)/fitz/bitmap.c \
	$(ERAPDF_DIR)/fitz/buffer.c \
	$(ERAPDF_DIR)/fitz/colorspace.c \
	$(ERAPDF_DIR)/fitz/compressed-buffer.c \
	$(ERAPDF_DIR)/fitz/context.c \
	$(ERAPDF_DIR)/fitz/crypt-aes.c \
	$(ERAPDF_DIR)/fitz/crypt-arc4.c \
	$(ERAPDF_DIR)/fitz/crypt-md5.c \
	$(ERAPDF_DIR)/fitz/crypt-sha2.c \
	$(ERAPDF_DIR)/fitz/device.c \
	$(ERAPDF_DIR)/fitz/document.c \
	$(ERAPDF_DIR)/fitz/document-all.c \
	$(ERAPDF_DIR)/fitz/draw-affine.c \
	$(ERAPDF_DIR)/fitz/draw-blend.c \
	$(ERAPDF_DIR)/fitz/draw-device.c \
	$(ERAPDF_DIR)/fitz/draw-edge.c \
	$(ERAPDF_DIR)/fitz/draw-glyph.c \
	$(ERAPDF_DIR)/fitz/draw-mesh.c \
	$(ERAPDF_DIR)/fitz/draw-paint.c \
	$(ERAPDF_DIR)/fitz/draw-path.c \
	$(ERAPDF_DIR)/fitz/draw-scale-simple.c \
	$(ERAPDF_DIR)/fitz/draw-unpack.c \
	$(ERAPDF_DIR)/fitz/error.c \
	$(ERAPDF_DIR)/fitz/filter-basic.c \
	$(ERAPDF_DIR)/fitz/filter-dct.c \
	$(ERAPDF_DIR)/fitz/filter-fax.c \
	$(ERAPDF_DIR)/fitz/filter-flate.c \
	$(ERAPDF_DIR)/fitz/filter-jbig2.c \
	$(ERAPDF_DIR)/fitz/filter-leech.c \
	$(ERAPDF_DIR)/fitz/filter-lzw.c \
	$(ERAPDF_DIR)/fitz/filter-predict.c \
	$(ERAPDF_DIR)/fitz/font.c \
	$(ERAPDF_DIR)/fitz/ftoa.c \
	$(ERAPDF_DIR)/fitz/function.c \
	$(ERAPDF_DIR)/fitz/geometry.c \
	$(ERAPDF_DIR)/fitz/getopt.c \
	$(ERAPDF_DIR)/fitz/glyph.c \
	$(ERAPDF_DIR)/fitz/halftone.c \
	$(ERAPDF_DIR)/fitz/hash.c \
	$(ERAPDF_DIR)/fitz/image.c \
	$(ERAPDF_DIR)/fitz/jmemcust.c \
	$(ERAPDF_DIR)/fitz/link.c \
	$(ERAPDF_DIR)/fitz/list-device.c \
	$(ERAPDF_DIR)/fitz/load-jpeg.c \
	$(ERAPDF_DIR)/fitz/load-jpx.c \
	$(ERAPDF_DIR)/fitz/load-jxr.c \
	$(ERAPDF_DIR)/fitz/load-png.c \
	$(ERAPDF_DIR)/fitz/load-tiff.c \
	$(ERAPDF_DIR)/fitz/memento.c \
	$(ERAPDF_DIR)/fitz/memory.c \
	$(ERAPDF_DIR)/fitz/outline.c \
	$(ERAPDF_DIR)/fitz/output.c \
	$(ERAPDF_DIR)/fitz/output-pcl.c \
	$(ERAPDF_DIR)/fitz/output-pwg.c \
	$(ERAPDF_DIR)/fitz/path.c \
	$(ERAPDF_DIR)/fitz/pixmap.c \
	$(ERAPDF_DIR)/fitz/printf.c \
	$(ERAPDF_DIR)/fitz/shade.c \
	$(ERAPDF_DIR)/fitz/stext-device.c \
	$(ERAPDF_DIR)/fitz/stext-output.c \
	$(ERAPDF_DIR)/fitz/stext-paragraph.c \
	$(ERAPDF_DIR)/fitz/stext-search.c \
	$(ERAPDF_DIR)/fitz/store.c \
	$(ERAPDF_DIR)/fitz/stream-open.c \
	$(ERAPDF_DIR)/fitz/stream-prog.c \
	$(ERAPDF_DIR)/fitz/stream-read.c \
	$(ERAPDF_DIR)/fitz/strtod.c \
	$(ERAPDF_DIR)/fitz/string.c \
	$(ERAPDF_DIR)/fitz/svg-device.c \
	$(ERAPDF_DIR)/fitz/text.c \
	$(ERAPDF_DIR)/fitz/time.c \
	$(ERAPDF_DIR)/fitz/trace-device.c \
	$(ERAPDF_DIR)/fitz/transition.c \
	$(ERAPDF_DIR)/fitz/ucdn.c \
	$(ERAPDF_DIR)/fitz/unzip.c \
	$(ERAPDF_DIR)/fitz/xml.c

include $(BUILD_EXECUTABLE)
