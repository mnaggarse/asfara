#include "ArabicShaper.h"

#include <algorithm>
#include <unordered_map>

namespace kotoby {

namespace {

struct ArabicForm {
    uint32_t isolated;
    uint32_t finalForm;
    uint32_t initial;
    uint32_t medial;
    bool joinsNext; // True if dual-joining (connects to following char in logical order)
};

// Standard Unicode Arabic Presentation Forms-B mapping (ISO/IEC 10646).
const std::unordered_map<uint32_t, ArabicForm>& getArabicForms() {
    static const std::unordered_map<uint32_t, ArabicForm> table = {
        {0x0621, {0xFE80, 0xFE80, 0x0000, 0x0000, false}}, // HAMZA
        {0x0622, {0xFE81, 0xFE82, 0x0000, 0x0000, false}}, // ALEF WITH MADDA
        {0x0623, {0xFE83, 0xFE84, 0x0000, 0x0000, false}}, // ALEF WITH HAMZA ABOVE
        {0x0624, {0xFE85, 0xFE86, 0x0000, 0x0000, false}}, // WAW WITH HAMZA
        {0x0625, {0xFE87, 0xFE88, 0x0000, 0x0000, false}}, // ALEF WITH HAMZA BELOW
        {0x0626, {0xFE89, 0xFE8A, 0xFE8B, 0xFE8C, true}},  // YEH WITH HAMZA
        {0x0627, {0xFE8D, 0xFE8E, 0x0000, 0x0000, false}}, // ALEF
        {0x0628, {0xFE8F, 0xFE90, 0xFE91, 0xFE92, true}},  // BEH
        {0x0629, {0xFE93, 0xFE94, 0x0000, 0x0000, false}}, // TEH MARBUTA
        {0x062A, {0xFE95, 0xFE96, 0xFE97, 0xFE98, true}},  // TEH
        {0x062B, {0xFE99, 0xFE9A, 0xFE9B, 0xFE9C, true}},  // THEH
        {0x062C, {0xFE9D, 0xFE9E, 0xFE9F, 0xFEA0, true}},  // JEEM
        {0x062D, {0xFEA1, 0xFEA2, 0xFEA3, 0xFEA4, true}},  // HAH
        {0x062E, {0xFEA5, 0xFEA6, 0xFEA7, 0xFEA8, true}},  // KHAH
        {0x062F, {0xFEA9, 0xFEAA, 0x0000, 0x0000, false}}, // DAL
        {0x0630, {0xFEAB, 0xFEAC, 0x0000, 0x0000, false}}, // THAL
        {0x0631, {0xFEAD, 0xFEAE, 0x0000, 0x0000, false}}, // REH
        {0x0632, {0xFEAF, 0xFEB0, 0x0000, 0x0000, false}}, // ZAIN
        {0x0633, {0xFEB1, 0xFEB2, 0xFEB3, 0xFEB4, true}},  // SEEN
        {0x0634, {0xFEB5, 0xFEB6, 0xFEB7, 0xFEB8, true}},  // SHEEN
        {0x0635, {0xFEB9, 0xFEBA, 0xFEBB, 0xFEBC, true}},  // SAD
        {0x0636, {0xFEBD, 0xFEBE, 0xFEBF, 0xFEC0, true}},  // DAD
        {0x0637, {0xFEC1, 0xFEC2, 0xFEC3, 0xFEC4, true}},  // TAH
        {0x0638, {0xFEC5, 0xFEC6, 0xFEC7, 0xFEC8, true}},  // ZAH
        {0x0639, {0xFEC9, 0xFECA, 0xFECB, 0xFECC, true}},  // AIN
        {0x063A, {0xFECD, 0xFECE, 0xFECF, 0xFED0, true}},  // GHAIN
        {0x0640, {0x0640, 0x0640, 0x0640, 0x0640, true}},  // TATWEEL
        {0x0641, {0xFED1, 0xFED2, 0xFED3, 0xFED4, true}},  // FEH
        {0x0642, {0xFED5, 0xFED6, 0xFED7, 0xFED8, true}},  // QAF
        {0x0643, {0xFED9, 0xFEDA, 0xFEDB, 0xFEDC, true}},  // KAF
        {0x0644, {0xFEDD, 0xFEDE, 0xFEDF, 0xFEE0, true}},  // LAM
        {0x0645, {0xFEE1, 0xFEE2, 0xFEE3, 0xFEE4, true}},  // MEEM
        {0x0646, {0xFEE5, 0xFEE6, 0xFEE7, 0xFEE8, true}},  // NOON
        {0x0647, {0xFEE9, 0xFEEA, 0xFEEB, 0xFEEC, true}},  // HEH
        {0x0648, {0xFEED, 0xFEEE, 0x0000, 0x0000, false}}, // WAW
        {0x0649, {0xFEEF, 0xFEF0, 0x0000, 0x0000, false}}, // ALEF MAKSURA
        {0x064A, {0xFEF1, 0xFEF2, 0xFEF3, 0xFEF4, true}},  // YEH
        {0x0671, {0xFB50, 0xFB51, 0x0000, 0x0000, false}}, // ALEF WASLA
        {0x067E, {0xFB56, 0xFB57, 0xFB58, 0xFB59, true}},  // PEH
        {0x0686, {0xFB7A, 0xFB7B, 0xFB7C, 0xFB7D, true}},  // TCHEH
        {0x0698, {0xFB8A, 0xFB8B, 0x0000, 0x0000, false}}, // JEH
        {0x06A9, {0xFB8E, 0xFB8F, 0xFB90, 0xFB91, true}},  // KEHEH
        {0x06AF, {0xFB92, 0xFB93, 0xFB94, 0xFB95, true}},  // GAF
        {0x06CC, {0xFBFC, 0xFBFD, 0xFBFE, 0xFBFF, true}},  // FARSI YEH
    };
    return table;
}

bool isTashkeel(uint32_t cp) {
    return (cp >= 0x064B && cp <= 0x065F) || cp == 0x0670 || (cp >= 0x06D6 && cp <= 0x06ED);
}

uint32_t lamAlefLigature(uint32_t alefCp, bool prevJoins) {
    switch (alefCp) {
        case 0x0622: return prevJoins ? 0xFEF6 : 0xFEF5;
        case 0x0623: return prevJoins ? 0xFEF8 : 0xFEF7;
        case 0x0625: return prevJoins ? 0xFEFA : 0xFEF9;
        case 0x0627: return prevJoins ? 0xFEFC : 0xFEFB;
        default: return 0;
    }
}

uint32_t mirrorBracket(uint32_t cp) {
    switch (cp) {
        case '(': return ')';
        case ')': return '(';
        case '[': return ']';
        case ']': return '[';
        case '{': return '}';
        case '}': return '{';
        case '<': return '>';
        case '>': return '<';
        case 0x00AB: return 0x00BB; // « »
        case 0x00BB: return 0x00AB;
        default: return cp;
    }
}

enum class CharDir {
    RTL,
    LTR,
    NUMBER,
    NEUTRAL,
};

CharDir classifyDir(uint32_t cp) {
    if (isArabicCodepoint(cp) || (cp >= 0x0590 && cp <= 0x05FF) ||
        (cp >= 0xFB50 && cp <= 0xFDFF) || (cp >= 0xFE70 && cp <= 0xFEFC)) {
        return CharDir::RTL;
    }
    if ((cp >= '0' && cp <= '9') || (cp >= 0x0660 && cp <= 0x0669) || (cp >= 0x06F0 && cp <= 0x06F9)) {
        return CharDir::NUMBER;
    }
    if ((cp >= 'A' && cp <= 'Z') || (cp >= 'a' && cp <= 'z') || (cp >= 0x00C0 && cp <= 0x024F)) {
        return CharDir::LTR;
    }
    return CharDir::NEUTRAL;
}

bool prevJoinsForward(const std::vector<uint32_t>& cps, int idx) {
    const auto& forms = getArabicForms();
    for (int i = idx - 1; i >= 0; --i) {
        if (isTashkeel(cps[i])) continue;
        auto it = forms.find(cps[i]);
        return it != forms.end() && it->second.joinsNext;
    }
    return false;
}

bool nextAcceptsJoin(const std::vector<uint32_t>& cps, int idx) {
    const auto& forms = getArabicForms();
    for (int i = idx + 1; i < static_cast<int>(cps.size()); ++i) {
        if (isTashkeel(cps[i])) continue;
        return forms.find(cps[i]) != forms.end();
    }
    return false;
}

void appendUtf8(std::string& out, uint32_t cp) {
    if (cp <= 0x7F) {
        out.push_back(static_cast<char>(cp));
    } else if (cp <= 0x7FF) {
        out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else if (cp <= 0xFFFF) {
        out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else if (cp <= 0x10FFFF) {
        out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    }
}

} // namespace

bool isArabicCodepoint(uint32_t cp) {
    return (cp >= 0x0600 && cp <= 0x06FF) ||
           (cp >= 0x0750 && cp <= 0x077F) ||
           (cp >= 0x08A0 && cp <= 0x08FF) ||
           (cp >= 0xFB50 && cp <= 0xFDFF) ||
           (cp >= 0xFE70 && cp <= 0xFEFC);
}

std::vector<uint32_t> utf8ToUtf32(const std::string& utf8) {
    std::vector<uint32_t> out;
    out.reserve(utf8.size());
    size_t i = 0;
    const size_t n = utf8.size();
    while (i < n) {
        uint8_t c = static_cast<uint8_t>(utf8[i]);
        uint32_t cp = 0xFFFD;
        if (c < 0x80) {
            cp = c;
            i += 1;
        } else if ((c & 0xE0) == 0xC0 && i + 1 < n) {
            uint8_t c1 = static_cast<uint8_t>(utf8[i + 1]);
            if ((c1 & 0xC0) == 0x80) {
                cp = ((c & 0x1F) << 6) | (c1 & 0x3F);
                i += 2;
            } else {
                i += 1;
            }
        } else if ((c & 0xF0) == 0xE0 && i + 2 < n) {
            uint8_t c1 = static_cast<uint8_t>(utf8[i + 1]);
            uint8_t c2 = static_cast<uint8_t>(utf8[i + 2]);
            if ((c1 & 0xC0) == 0x80 && (c2 & 0xC0) == 0x80) {
                cp = ((c & 0x0F) << 12) | ((c1 & 0x3F) << 6) | (c2 & 0x3F);
                i += 3;
            } else {
                i += 1;
            }
        } else if ((c & 0xF8) == 0xF0 && i + 3 < n) {
            uint8_t c1 = static_cast<uint8_t>(utf8[i + 1]);
            uint8_t c2 = static_cast<uint8_t>(utf8[i + 2]);
            uint8_t c3 = static_cast<uint8_t>(utf8[i + 3]);
            if ((c1 & 0xC0) == 0x80 && (c2 & 0xC0) == 0x80 && (c3 & 0xC0) == 0x80) {
                cp = ((c & 0x07) << 18) | ((c1 & 0x3F) << 12) | ((c2 & 0x3F) << 6) | (c3 & 0x3F);
                i += 4;
            } else {
                i += 1;
            }
        } else {
            i += 1;
        }
        out.push_back(cp);
    }
    return out;
}

std::vector<uint8_t> encodePdfTextString(const std::string& utf8) {
    bool ascii = true;
    for (unsigned char ch : utf8) {
        if (ch >= 0x80) {
            ascii = false;
            break;
        }
    }
    std::vector<uint8_t> bytes;
    if (ascii) {
        bytes.assign(utf8.begin(), utf8.end());
        return bytes;
    }
    // PDF 1.7 UTF-16BE with BOM (0xFE 0xFF)
    bytes.push_back(0xFE);
    bytes.push_back(0xFF);
    for (uint32_t cp : utf8ToUtf32(utf8)) {
        if (cp <= 0xFFFF) {
            bytes.push_back(static_cast<uint8_t>((cp >> 8) & 0xFF));
            bytes.push_back(static_cast<uint8_t>(cp & 0xFF));
        } else {
            uint32_t v = cp - 0x10000;
            uint16_t hi = static_cast<uint16_t>(0xD800 | (v >> 10));
            uint16_t lo = static_cast<uint16_t>(0xDC00 | (v & 0x3FF));
            bytes.push_back(static_cast<uint8_t>((hi >> 8) & 0xFF));
            bytes.push_back(static_cast<uint8_t>(hi & 0xFF));
            bytes.push_back(static_cast<uint8_t>((lo >> 8) & 0xFF));
            bytes.push_back(static_cast<uint8_t>(lo & 0xFF));
        }
    }
    return bytes;
}

std::vector<ShapedChar> shapeAndReorderLine(const std::string& utf8Line, bool* outIsRtl) {
    const auto cps = utf8ToUtf32(utf8Line);
    const auto& forms = getArabicForms();

    // Determine paragraph base direction from first strong character.
    bool isRtl = false;
    for (uint32_t cp : cps) {
        CharDir d = classifyDir(cp);
        if (d == CharDir::RTL) {
            isRtl = true;
            break;
        }
        if (d == CharDir::LTR) {
            isRtl = false;
            break;
        }
    }
    if (outIsRtl) *outIsRtl = isRtl;

    // Step 1: Arabic contextual shaping & Lam-Alef ligatures.
    std::vector<ShapedChar> shaped;
    shaped.reserve(cps.size());
    for (size_t i = 0; i < cps.size(); ++i) {
        uint32_t cp = cps[i];
        // Handle Lam + optional tashkeel + Alef ligature.
        if (cp == 0x0644) {
            size_t nextIdx = i + 1;
            while (nextIdx < cps.size() && isTashkeel(cps[nextIdx])) nextIdx++;
            if (nextIdx < cps.size()) {
                uint32_t alefCp = cps[nextIdx];
                uint32_t lig = lamAlefLigature(alefCp, prevJoinsForward(cps, static_cast<int>(i)));
                if (lig != 0) {
                    shaped.push_back({lig, cp, alefCp});
                    i = nextIdx;
                    continue;
                }
            }
        }

        auto it = forms.find(cp);
        if (it != forms.end()) {
            bool joinPrev = prevJoinsForward(cps, static_cast<int>(i));
            bool joinNext = it->second.joinsNext && nextAcceptsJoin(cps, static_cast<int>(i));
            uint32_t glyph = it->second.isolated;
            if (joinPrev && joinNext && it->second.medial != 0) {
                glyph = it->second.medial;
            } else if (joinPrev && it->second.finalForm != 0) {
                glyph = it->second.finalForm;
            } else if (joinNext && it->second.initial != 0) {
                glyph = it->second.initial;
            }
            shaped.push_back({glyph, cp});
        } else {
            shaped.push_back({cp, cp});
        }
    }

    if (!isRtl) {
        // Still reorder any embedded RTL runs inside an LTR line.
        std::vector<ShapedChar> result;
        result.reserve(shaped.size());
        size_t i = 0;
        while (i < shaped.size()) {
            if (classifyDir(shaped[i].logicalUnicode) == CharDir::RTL) {
                size_t start = i;
                while (i < shaped.size()) {
                    CharDir d = classifyDir(shaped[i].logicalUnicode);
                    if (d == CharDir::RTL) {
                        i++;
                    } else if (d == CharDir::NEUTRAL && i + 1 < shaped.size() &&
                               classifyDir(shaped[i + 1].logicalUnicode) == CharDir::RTL) {
                        i++;
                    } else {
                        break;
                    }
                }
                for (size_t k = i; k > start; --k) {
                    ShapedChar sc = shaped[k - 1];
                    if (classifyDir(sc.logicalUnicode) == CharDir::NEUTRAL) {
                        sc.glyphUnicode = mirrorBracket(sc.glyphUnicode);
                    }
                    result.push_back(sc);
                }
            } else {
                result.push_back(shaped[i]);
                i++;
            }
        }
        return result;
    }

    // Step 2 (RTL base line): reverse entire sequence visually, then flip embedded LTR & number runs back.
    std::vector<ShapedChar> visual;
    visual.reserve(shaped.size());
    for (size_t k = shaped.size(); k > 0; --k) {
        ShapedChar sc = shaped[k - 1];
        sc.glyphUnicode = mirrorBracket(sc.glyphUnicode);
        visual.push_back(sc);
    }

    // Re-reverse contiguous LTR / NUMBER runs so Latin words, numbers, and attached symbols read left-to-right.
    auto isLtrSymbol = [](uint32_t cp) -> bool {
        return cp == '.' || cp == ',' || cp == '-' || cp == ':' || cp == '/' ||
               cp == '+' || cp == '%' || cp == '$' || cp == '_' || cp == '@' ||
               cp == '#' || cp == '=' || cp == ' ';
    };
    auto isTrailingLtrSuffix = [](uint32_t cp) -> bool {
        return cp == '+' || cp == '%' || cp == '#' || cp == '$';
    };
    size_t i = 0;
    while (i < visual.size()) {
        CharDir d = classifyDir(visual[i].logicalUnicode);
        if (d == CharDir::LTR || d == CharDir::NUMBER) {
            size_t start = i;
            // Include immediately preceding (logically trailing in RTL visual order) suffix like C++ or 100%.
            while (start > 0 && isTrailingLtrSuffix(visual[start - 1].logicalUnicode)) {
                start--;
            }
            size_t end = i + 1;
            while (end < visual.size()) {
                CharDir nd = classifyDir(visual[end].logicalUnicode);
                if (nd == CharDir::LTR || nd == CharDir::NUMBER) {
                    end++;
                } else if (nd == CharDir::NEUTRAL && isLtrSymbol(visual[end].logicalUnicode)) {
                    size_t peek = end + 1;
                    while (peek < visual.size() && isLtrSymbol(visual[peek].logicalUnicode)) peek++;
                    if (peek < visual.size()) {
                        CharDir pd = classifyDir(visual[peek].logicalUnicode);
                        if (pd == CharDir::LTR || pd == CharDir::NUMBER) {
                            end = peek + 1;
                            continue;
                        }
                    }
                    break;
                } else {
                    break;
                }
            }
            std::reverse(visual.begin() + start, visual.begin() + end);
            i = end;
        } else {
            i++;
        }
    }
    return visual;
}

std::vector<std::string> wrapUtf8TextByWidth(
    const std::string& utf8,
    float maxWidthPt,
    const std::function<float(uint32_t)>& measureAdvancePt
) {
    if (maxWidthPt < 16.f) maxWidthPt = 16.f;
    std::vector<std::string> lines;
    size_t start = 0;
    while (start <= utf8.size()) {
        size_t nl = utf8.find('\n', start);
        std::string para = (nl == std::string::npos) ? utf8.substr(start) : utf8.substr(start, nl - start);
        if (!para.empty() && para.back() == '\r') para.pop_back();

        auto cps = utf8ToUtf32(para);
        if (cps.empty()) {
            lines.emplace_back("");
        } else {
            size_t pos = 0;
            while (pos < cps.size()) {
                float accW = 0.f;
                size_t lastSpace = std::string::npos;
                size_t end = pos;
                while (end < cps.size()) {
                    float adv = measureAdvancePt ? measureAdvancePt(cps[end]) : 8.f;
                    if (end > pos && accW + adv > maxWidthPt) {
                        break;
                    }
                    accW += adv;
                    if (cps[end] == ' ') lastSpace = end;
                    end++;
                }
                size_t takeEnd = end;
                if (end < cps.size() && lastSpace != std::string::npos && lastSpace > pos) {
                    takeEnd = lastSpace;
                }
                if (takeEnd <= pos) takeEnd = pos + 1;
                std::string line;
                for (size_t k = pos; k < takeEnd; ++k) appendUtf8(line, cps[k]);
                lines.push_back(line);
                pos = takeEnd;
                while (pos < cps.size() && cps[pos] == ' ') pos++;
            }
        }
        if (nl == std::string::npos) break;
        start = nl + 1;
    }
    return lines;
}

std::vector<std::string> wrapUtf8Text(const std::string& utf8, int maxCharsPerLine) {
    if (maxCharsPerLine < 4) maxCharsPerLine = 4;
    std::vector<std::string> lines;
    size_t start = 0;
    while (start <= utf8.size()) {
        size_t nl = utf8.find('\n', start);
        std::string para = (nl == std::string::npos) ? utf8.substr(start) : utf8.substr(start, nl - start);
        if (!para.empty() && para.back() == '\r') para.pop_back();

        auto cps = utf8ToUtf32(para);
        if (cps.empty()) {
            lines.emplace_back("");
        } else {
            size_t pos = 0;
            while (pos < cps.size()) {
                size_t remaining = cps.size() - pos;
                size_t take = std::min(remaining, static_cast<size_t>(maxCharsPerLine));
                if (pos + take < cps.size()) {
                    size_t breakPos = take;
                    while (breakPos > 0 && cps[pos + breakPos] != ' ') breakPos--;
                    if (breakPos > 0) take = breakPos;
                }
                std::string line;
                for (size_t k = 0; k < take; ++k) appendUtf8(line, cps[pos + k]);
                lines.push_back(line);
                pos += take;
                while (pos < cps.size() && cps[pos] == ' ') pos++;
            }
        }

        if (nl == std::string::npos) break;
        start = nl + 1;
    }
    return lines;
}

} // namespace kotoby
