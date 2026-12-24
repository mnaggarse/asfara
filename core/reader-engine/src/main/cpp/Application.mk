APP_ABI := arm64-v8a
APP_PLATFORM := android-24
APP_STL := c++_static
APP_OPTIM := release
APP_CPPFLAGS := -std=c++17 -fexceptions -frtti -Wno-deprecated-declarations -Wno-unused-parameter -Wno-sign-compare
APP_CFLAGS := -Wno-deprecated-declarations -Wno-unused-parameter -Wno-sign-compare -Wno-pointer-sign -Wno-implicit-function-declaration -Wno-incompatible-pointer-types -Wno-int-conversion
APP_LDFLAGS := -Wl,-z,max-page-size=16384
