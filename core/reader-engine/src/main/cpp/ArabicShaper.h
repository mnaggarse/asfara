#ifndef KOTOBY_ARABIC_SHAPER_H
#define KOTOBY_ARABIC_SHAPER_H

#include <cstdint>
#include <string>
#include <vector>

namespace kotoby {

struct ShapedChar {
    uint32_t glyphUnicode; // Presentation form or original codepoint for FreeType lookup
    uint32_t logicalUnicode; // Original Unicode codepoint for /ToUnicode CMap
};

// Decodes UTF-8 string into UTF-32 codepoints (replacing malformed bytes safely).
std::vector<uint32_t> utf8ToUtf32(const std::string& utf8);

// Encodes UTF-8 string into PDF UTF-16BE bytes with BOM (0xFE 0xFF) if non-ASCII,
// otherwise returns ASCII bytes verbatim.
std::vector<uint8_t> encodePdfTextString(const std::string& utf8);

// Shapes Arabic letters into Unicode Presentation Forms-B (handling Lam-Alef ligatures)
// and reorders a single paragraph line into visual left-to-right order for PDF drawing.
std::vector<ShapedChar> shapeAndReorderLine(const std::string& utf8Line, bool* outIsRtl = nullptr);

// Splits UTF-8 text into wrapped lines fitting roughly within maxCharsPerLine.
std::vector<std::string> wrapUtf8Text(const std::string& utf8, int maxCharsPerLine);

bool isArabicCodepoint(uint32_t cp);

} // namespace kotoby

#endif // KOTOBY_ARABIC_SHAPER_H
