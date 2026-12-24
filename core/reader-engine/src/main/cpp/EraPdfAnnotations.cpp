#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <fstream>
#include <map>
#include <sstream>
#include <string>
#include <vector>

#include <ft2build.h>
#include FT_FREETYPE_H

#include "ore_log.h"
#include "StProtocol.h"
#include "EraPdfBridge.h"
#include "ArabicShaper.h"

namespace {

constexpr int ANNOT_TYPE_HIGHLIGHT = 1;
constexpr int ANNOT_TYPE_UNDERLINE = 2;
constexpr int ANNOT_TYPE_STRIKEOUT = 3;
constexpr int ANNOT_TYPE_TEXT = 4;
constexpr int ANNOT_TYPE_INK = 5;
constexpr int ANNOT_TYPE_FREETEXT = 6;
constexpr int ANNOT_TYPE_INK_HIGHLIGHT = 7;

fz_buffer *copyToFzBuffer(fz_context *ctx, const void *data, size_t size) {
    unsigned char *mem = static_cast<unsigned char *>(fz_malloc(ctx, size > 0 ? static_cast<int>(size) : 1));
    if (size > 0 && data) {
        memcpy(mem, data, size);
    }
    return fz_new_buffer_from_data(ctx, mem, static_cast<int>(size));
}

bool toFzAnnotType(int t, fz_annot_type *out) {
    switch (t) {
        case ANNOT_TYPE_HIGHLIGHT: *out = FZ_ANNOT_HIGHLIGHT; return true;
        case ANNOT_TYPE_UNDERLINE: *out = FZ_ANNOT_UNDERLINE; return true;
        case ANNOT_TYPE_STRIKEOUT: *out = FZ_ANNOT_STRIKEOUT; return true;
        case ANNOT_TYPE_TEXT: *out = FZ_ANNOT_TEXT; return true;
        case ANNOT_TYPE_INK: *out = FZ_ANNOT_INK; return true;
        case ANNOT_TYPE_INK_HIGHLIGHT: *out = FZ_ANNOT_INK; return true;
        case ANNOT_TYPE_FREETEXT: *out = FZ_ANNOT_FREETEXT; return true;
        default: return false;
    }
}

int fromFzAnnotType(fz_annot_type t) {
    switch (t) {
        case FZ_ANNOT_HIGHLIGHT: return ANNOT_TYPE_HIGHLIGHT;
        case FZ_ANNOT_UNDERLINE: return ANNOT_TYPE_UNDERLINE;
        case FZ_ANNOT_STRIKEOUT: return ANNOT_TYPE_STRIKEOUT;
        case FZ_ANNOT_TEXT: return ANNOT_TYPE_TEXT;
        case FZ_ANNOT_INK: return ANNOT_TYPE_INK;
        case FZ_ANNOT_FREETEXT: return ANNOT_TYPE_FREETEXT;
        default: return 0;
    }
}

std::string nowPdfDate() {
    time_t t = time(nullptr);
    struct tm utc {};
    gmtime_r(&t, &utc);
    char buf[32];
    snprintf(buf, sizeof(buf), "D:%04d%02d%02d%02d%02d%02dZ",
             utc.tm_year + 1900, utc.tm_mon + 1, utc.tm_mday,
             utc.tm_hour, utc.tm_min, utc.tm_sec);
    return buf;
}

void putPdfUtf8String(fz_context *ctx, pdf_document *doc, pdf_obj *dict, const char *key, const std::string &utf8) {
    auto bytes = kotoby::encodePdfTextString(utf8);
    pdf_dict_puts_drop(
        ctx, dict, key,
        pdf_new_string(ctx, doc, reinterpret_cast<const char *>(bytes.data()), static_cast<int>(bytes.size()))
    );
}

std::string readPdfUtf8String(fz_context *ctx, pdf_document *doc, pdf_obj *obj) {
    if (!obj) return "";
    char *s = pdf_to_utf8(ctx, doc, obj);
    if (!s) return "";
    std::string out(s);
    fz_free(ctx, s);
    return out;
}

void setAnnotColor(fz_context *ctx, pdf_document *doc, pdf_obj *obj, const float color[3]) {
    pdf_obj *col = pdf_new_array(ctx, doc, 3);
    pdf_array_push_drop(ctx, col, pdf_new_real(ctx, doc, std::clamp(color[0], 0.f, 1.f)));
    pdf_array_push_drop(ctx, col, pdf_new_real(ctx, doc, std::clamp(color[1], 0.f, 1.f)));
    pdf_array_push_drop(ctx, col, pdf_new_real(ctx, doc, std::clamp(color[2], 0.f, 1.f)));
    pdf_dict_put_drop(ctx, obj, PDF_NAME_C, col);
}

fz_point normToPage(const fz_rect &bounds, float nx, float ny) {
    fz_point pt;
    pt.x = bounds.x0 + nx * (bounds.x1 - bounds.x0);
    pt.y = bounds.y0 + ny * (bounds.y1 - bounds.y0);
    return pt;
}

fz_point pageToNorm(const fz_rect &bounds, fz_point pt) {
    float w = std::max(1e-4f, bounds.x1 - bounds.x0);
    float h = std::max(1e-4f, bounds.y1 - bounds.y0);
    fz_point n;
    n.x = (pt.x - bounds.x0) / w;
    n.y = (pt.y - bounds.y0) / h;
    return n;
}

fz_point pdfToPage(pdf_page *page, fz_point pdfPt) {
    fz_transform_point(&pdfPt, &page->ctm);
    return pdfPt;
}

fz_point pageToPdf(pdf_page *page, fz_point pagePt) {
    fz_matrix inv;
    fz_invert_matrix(&inv, &page->ctm);
    fz_transform_point(&pagePt, &inv);
    return pagePt;
}

void appendFloat(std::string &s, float v) {
    char buf[32];
    snprintf(buf, sizeof(buf), "%.3f", v);
    s += buf;
}

void putExtGState(fz_context *ctx, pdf_document *doc, pdf_obj *apObj, float alpha, const char *blendMode) {
    pdf_obj *res = pdf_dict_get(ctx, apObj, PDF_NAME_Resources);
    if (!res) {
        res = pdf_new_dict(ctx, doc, 2);
        pdf_dict_put_drop(ctx, apObj, PDF_NAME_Resources, res);
    }
    pdf_obj *gsDict = pdf_dict_gets(ctx, res, "ExtGState");
    if (!gsDict) {
        gsDict = pdf_new_dict(ctx, doc, 1);
        pdf_dict_puts_drop(ctx, res, "ExtGState", gsDict);
    }
    pdf_obj *gs = pdf_new_dict(ctx, doc, 4);
    pdf_dict_puts_drop(ctx, gs, "Type", pdf_new_name(ctx, doc, "ExtGState"));
    pdf_dict_puts_drop(ctx, gs, "ca", pdf_new_real(ctx, doc, alpha));
    pdf_dict_puts_drop(ctx, gs, "CA", pdf_new_real(ctx, doc, alpha));
    if (blendMode && blendMode[0] != '\0') {
        pdf_dict_puts_drop(ctx, gs, "BM", pdf_new_name(ctx, doc, blendMode));
    }
    pdf_dict_puts_drop(ctx, gsDict, "GS0", gs);
}

void setApStream(fz_context *ctx, pdf_document *doc, pdf_annot *annot, const fz_rect &pdfBbox, const std::string &ops, float alpha, const char *blendMode = nullptr, pdf_obj *fontDictOrNull = nullptr) {
    fz_matrix identity = fz_identity;
    pdf_obj *apObj = pdf_new_xobject(ctx, doc, &pdfBbox, &identity);
    putExtGState(ctx, doc, apObj, alpha, blendMode);

    if (fontDictOrNull) {
        pdf_obj *res = pdf_dict_get(ctx, apObj, PDF_NAME_Resources);
        pdf_obj *fonts = pdf_dict_get(ctx, res, PDF_NAME_Font);
        if (!fonts) {
            fonts = pdf_new_dict(ctx, doc, 1);
            pdf_dict_put_drop(ctx, res, PDF_NAME_Font, fonts);
        }
        pdf_dict_puts(ctx, fonts, "F0", fontDictOrNull);
    }

    fz_buffer *buf = copyToFzBuffer(ctx, ops.data(), ops.size());
    fz_try(ctx) {
        pdf_update_stream(ctx, doc, apObj, buf, 0);
    } fz_always(ctx) {
        fz_drop_buffer(ctx, buf);
    } fz_catch(ctx) {
        pdf_drop_obj(ctx, apObj);
        fz_rethrow(ctx);
    }

    pdf_obj *apDict = pdf_dict_get(ctx, annot->obj, PDF_NAME_AP);
    if (!apDict || !pdf_is_dict(ctx, apDict)) {
        apDict = pdf_new_dict(ctx, doc, 1);
        pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_AP, apDict);
    }
    pdf_dict_put_drop(ctx, apDict, PDF_NAME_N, apObj);
    if (annot->ap) {
        pdf_drop_xobject(ctx, annot->ap);
        annot->ap = nullptr;
    }
}

void buildMarkupAppearance(
    fz_context *ctx,
    pdf_document *doc,
    pdf_page *page,
    pdf_annot *annot,
    int type,
    const std::vector<fz_point> &pdfQuads,
    const float color[3],
    float alpha
) {
    if (pdfQuads.size() < 4) return;
    fz_rect bbox = fz_empty_rect;
    for (size_t i = 0; i < pdfQuads.size(); ++i) {
        if (i == 0) {
            bbox.x0 = bbox.x1 = pdfQuads[i].x;
            bbox.y0 = bbox.y1 = pdfQuads[i].y;
        } else {
            fz_include_point_in_rect(&bbox, &pdfQuads[i]);
        }
    }
    bbox.x0 -= 2.f; bbox.y0 -= 2.f; bbox.x1 += 2.f; bbox.y1 += 2.f;
    pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_Rect, pdf_new_rect(ctx, doc, &bbox));
    annot->rect = bbox;
    annot->pagerect = bbox;
    fz_transform_rect(&annot->pagerect, &page->ctm);

    std::string ops;
    ops += "q /GS0 gs ";
    if (type == ANNOT_TYPE_HIGHLIGHT) {
        appendFloat(ops, color[0]); ops += " ";
        appendFloat(ops, color[1]); ops += " ";
        appendFloat(ops, color[2]); ops += " rg\n";
        for (size_t i = 0; i + 3 < pdfQuads.size(); i += 4) {
            // Quads stored in PDF spec order: TL, TR, BL, BR
            const auto &tl = pdfQuads[i];
            const auto &tr = pdfQuads[i + 1];
            const auto &bl = pdfQuads[i + 2];
            const auto &br = pdfQuads[i + 3];
            appendFloat(ops, bl.x); ops += " "; appendFloat(ops, bl.y); ops += " m ";
            appendFloat(ops, br.x); ops += " "; appendFloat(ops, br.y); ops += " l ";
            appendFloat(ops, tr.x); ops += " "; appendFloat(ops, tr.y); ops += " l ";
            appendFloat(ops, tl.x); ops += " "; appendFloat(ops, tl.y); ops += " l h f\n";
        }
    } else {
        appendFloat(ops, color[0]); ops += " ";
        appendFloat(ops, color[1]); ops += " ";
        appendFloat(ops, color[2]); ops += " RG\n";
        for (size_t i = 0; i + 3 < pdfQuads.size(); i += 4) {
            const auto &tl = pdfQuads[i];
            const auto &tr = pdfQuads[i + 1];
            const auto &bl = pdfQuads[i + 2];
            const auto &br = pdfQuads[i + 3];
            float h = std::max(4.f, std::hypot(tl.x - bl.x, tl.y - bl.y));
            float lw = std::clamp(h * 0.08f, 0.8f, 2.5f);
            float t = (type == ANNOT_TYPE_UNDERLINE) ? 0.12f : 0.45f;
            fz_point p0 = {bl.x + (tl.x - bl.x) * t, bl.y + (tl.y - bl.y) * t};
            fz_point p1 = {br.x + (tr.x - br.x) * t, br.y + (tr.y - br.y) * t};
            appendFloat(ops, lw); ops += " w 1 J ";
            appendFloat(ops, p0.x); ops += " "; appendFloat(ops, p0.y); ops += " m ";
            appendFloat(ops, p1.x); ops += " "; appendFloat(ops, p1.y); ops += " l S\n";
        }
    }
    ops += "Q\n";
    // Use Darken blend mode at 100% opacity so overlapping highlights never darken while black text stays crisp.
    const bool isHighlight = (type == ANNOT_TYPE_HIGHLIGHT);
    setApStream(ctx, doc, annot, bbox, ops, isHighlight ? 1.f : alpha, isHighlight ? "Darken" : nullptr);
}

// Checks whether an annotation's normal appearance stream uses a highlighter blend mode (/Darken or /Multiply)
// to distinguish freehand highlighter Ink annotations from regular opaque Ink pens.
bool annotIsHighlighterBlend(fz_context *ctx, pdf_annot *annot) {
    if (!annot || !annot->obj) return false;
    pdf_obj *apDict = pdf_dict_get(ctx, annot->obj, PDF_NAME_AP);
    if (!apDict || !pdf_is_dict(ctx, apDict)) return false;
    pdf_obj *apN = pdf_dict_get(ctx, apDict, PDF_NAME_N);
    if (!apN || !pdf_is_dict(ctx, apN)) return false;
    pdf_obj *res = pdf_dict_get(ctx, apN, PDF_NAME_Resources);
    if (!res || !pdf_is_dict(ctx, res)) return false;
    pdf_obj *gsDict = pdf_dict_gets(ctx, res, "ExtGState");
    if (!gsDict || !pdf_is_dict(ctx, gsDict)) return false;
    int len = pdf_dict_len(ctx, gsDict);
    for (int i = 0; i < len; ++i) {
        pdf_obj *gs = pdf_dict_get_val(ctx, gsDict, i);
        if (!gs || !pdf_is_dict(ctx, gs)) continue;
        pdf_obj *bm = pdf_dict_gets(ctx, gs, "BM");
        if (bm && pdf_is_name(ctx, bm)) {
            const char *name = pdf_to_name(ctx, bm);
            if (name && (strcmp(name, "Darken") == 0 || strcmp(name, "Multiply") == 0)) return true;
        }
    }
    return false;
}

void buildInkAppearance(
    fz_context *ctx,
    pdf_document *doc,
    pdf_page *page,
    pdf_annot *annot,
    const std::vector<std::vector<fz_point>> &pdfPaths,
    const float color[3],
    float alpha,
    float thickness,
    bool isHighlighter = false
) {
    if (pdfPaths.empty()) return;
    fz_rect bbox = fz_empty_rect;
    bool first = true;
    for (const auto &stroke : pdfPaths) {
        for (const auto &pt : stroke) {
            if (first) {
                bbox.x0 = bbox.x1 = pt.x;
                bbox.y0 = bbox.y1 = pt.y;
                first = false;
            } else {
                fz_include_point_in_rect(&bbox, &pt);
            }
        }
    }
    if (first) return;
    float pad = std::max(2.f, thickness * 1.5f);
    bbox.x0 -= pad; bbox.y0 -= pad; bbox.x1 += pad; bbox.y1 += pad;
    pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_Rect, pdf_new_rect(ctx, doc, &bbox));
    annot->rect = bbox;
    annot->pagerect = bbox;
    fz_transform_rect(&annot->pagerect, &page->ctm);

    std::string ops;
    ops += "q /GS0 gs 1 J 1 j ";
    appendFloat(ops, thickness); ops += " w ";
    appendFloat(ops, color[0]); ops += " ";
    appendFloat(ops, color[1]); ops += " ";
    appendFloat(ops, color[2]); ops += " RG\n";
    for (const auto &stroke : pdfPaths) {
        if (stroke.empty()) continue;
        appendFloat(ops, stroke[0].x); ops += " "; appendFloat(ops, stroke[0].y); ops += " m\n";
        if (stroke.size() == 1) {
            appendFloat(ops, stroke[0].x + 0.1f); ops += " "; appendFloat(ops, stroke[0].y + 0.1f); ops += " l\n";
        } else {
            for (size_t i = 1; i < stroke.size(); ++i) {
                appendFloat(ops, stroke[i].x); ops += " "; appendFloat(ops, stroke[i].y); ops += " l\n";
            }
        }
        ops += "S\n";
    }
    ops += "Q\n";
    setApStream(ctx, doc, annot, bbox, ops, isHighlighter ? 1.f : alpha, isHighlighter ? "Darken" : nullptr);
}

void buildStickyNoteAppearance(
    fz_context *ctx,
    pdf_document *doc,
    pdf_annot *annot,
    const float color[3],
    float alpha
) {
    fz_rect bbox = annot->rect;
    float x = bbox.x0, y = bbox.y0;
    float w = std::max(18.f, bbox.x1 - bbox.x0);
    float h = std::max(18.f, bbox.y1 - bbox.y0);
    std::string ops;
    ops += "q /GS0 gs 1 w 1 j ";
    appendFloat(ops, color[0]); ops += " ";
    appendFloat(ops, color[1]); ops += " ";
    appendFloat(ops, color[2]); ops += " rg 0.25 0.2 0.1 RG\n";
    // Rounded note icon silhouette
    float r = w * 0.16f;
    appendFloat(ops, x + r); ops += " "; appendFloat(ops, y + h * 0.2f); ops += " m ";
    appendFloat(ops, x + w - r); ops += " "; appendFloat(ops, y + h * 0.2f); ops += " l ";
    appendFloat(ops, x + w - r); ops += " "; appendFloat(ops, y + h - r); ops += " l ";
    appendFloat(ops, x + r); ops += " "; appendFloat(ops, y + h - r); ops += " l h B\n";
    // Little text lines
    appendFloat(ops, x + w * 0.28f); ops += " "; appendFloat(ops, y + h * 0.62f); ops += " m ";
    appendFloat(ops, x + w * 0.72f); ops += " "; appendFloat(ops, y + h * 0.62f); ops += " l S\n";
    appendFloat(ops, x + w * 0.28f); ops += " "; appendFloat(ops, y + h * 0.44f); ops += " m ";
    appendFloat(ops, x + w * 0.62f); ops += " "; appendFloat(ops, y + h * 0.44f); ops += " l S\n";
    ops += "Q\n";
    setApStream(ctx, doc, annot, bbox, ops, alpha, nullptr);
}

// Loads entire file bytes for embedding into PDF /FontFile2.
std::vector<uint8_t> readFileBytes(const std::string &path) {
    std::ifstream ifs(path, std::ios::binary | std::ios::ate);
    if (!ifs) return {};
    std::streamsize sz = ifs.tellg();
    if (sz <= 0 || sz > 8 * 1024 * 1024) return {};
    std::vector<uint8_t> buf(static_cast<size_t>(sz));
    ifs.seekg(0, std::ios::beg);
    if (!ifs.read(reinterpret_cast<char *>(buf.data()), sz)) return {};
    return buf;
}

// Embeds IBM Plex Sans Arabic TTF as a standard /Type0 (/Identity-H) + /CIDFontType2 font
// with accurate glyph widths and /ToUnicode CMap so Arabic FreeText renders properly in Xodo/Adobe/Kotoby.
pdf_obj *buildEmbeddedUnicodeFont(
    fz_context *ctx,
    pdf_document *doc,
    const std::string &fontPath,
    const std::map<uint16_t, std::pair<int, uint32_t>> &usedGlyphs // gid -> (width1000, logicalUnicode)
) {
    auto fontBytes = readFileBytes(fontPath);
    if (fontBytes.empty()) return nullptr;

    pdf_obj *fontFileRef = nullptr;
    fz_buffer *ffBuf = copyToFzBuffer(ctx, fontBytes.data(), fontBytes.size());
    fz_try(ctx) {
        pdf_obj *ffDict = pdf_new_dict(ctx, doc, 2);
        pdf_dict_puts_drop(ctx, ffDict, "Length1", pdf_new_int(ctx, doc, static_cast<int>(fontBytes.size())));
        fontFileRef = pdf_new_ref(ctx, doc, ffDict);
        pdf_drop_obj(ctx, ffDict);
        pdf_update_stream(ctx, doc, fontFileRef, ffBuf, 0);
    } fz_always(ctx) {
        fz_drop_buffer(ctx, ffBuf);
    } fz_catch(ctx) {
        pdf_drop_obj(ctx, fontFileRef);
        return nullptr;
    }

    // FontDescriptor
    pdf_obj *fd = pdf_new_dict(ctx, doc, 8);
    pdf_dict_puts_drop(ctx, fd, "Type", pdf_new_name(ctx, doc, "FontDescriptor"));
    pdf_dict_puts_drop(ctx, fd, "FontName", pdf_new_name(ctx, doc, "IBMPlexSansArabic-Regular"));
    pdf_dict_puts_drop(ctx, fd, "Flags", pdf_new_int(ctx, doc, 4));
    pdf_obj *fBBox = pdf_new_array(ctx, doc, 4);
    pdf_array_push_drop(ctx, fBBox, pdf_new_int(ctx, doc, -250));
    pdf_array_push_drop(ctx, fBBox, pdf_new_int(ctx, doc, -350));
    pdf_array_push_drop(ctx, fBBox, pdf_new_int(ctx, doc, 1200));
    pdf_array_push_drop(ctx, fBBox, pdf_new_int(ctx, doc, 1100));
    pdf_dict_puts_drop(ctx, fd, "FontBBox", fBBox);
    pdf_dict_puts_drop(ctx, fd, "ItalicAngle", pdf_new_int(ctx, doc, 0));
    pdf_dict_puts_drop(ctx, fd, "Ascent", pdf_new_int(ctx, doc, 920));
    pdf_dict_puts_drop(ctx, fd, "Descent", pdf_new_int(ctx, doc, -280));
    pdf_dict_puts_drop(ctx, fd, "CapHeight", pdf_new_int(ctx, doc, 700));
    pdf_dict_puts_drop(ctx, fd, "StemV", pdf_new_int(ctx, doc, 80));
    pdf_dict_puts_drop(ctx, fd, "FontFile2", fontFileRef);
    pdf_obj *fdRef = pdf_new_ref(ctx, doc, fd);
    pdf_drop_obj(ctx, fd);

    // /W widths array: [ gid [width] ... ]
    pdf_obj *wArr = pdf_new_array(ctx, doc, static_cast<int>(usedGlyphs.size() * 2));
    for (const auto &entry : usedGlyphs) {
        pdf_array_push_drop(ctx, wArr, pdf_new_int(ctx, doc, entry.first));
        pdf_obj *single = pdf_new_array(ctx, doc, 1);
        pdf_array_push_drop(ctx, single, pdf_new_int(ctx, doc, entry.second.first));
        pdf_array_push_drop(ctx, wArr, single);
    }

    // CIDSystemInfo
    pdf_obj *csi = pdf_new_dict(ctx, doc, 3);
    pdf_dict_puts_drop(ctx, csi, "Registry", pdf_new_string(ctx, doc, "Adobe", 5));
    pdf_dict_puts_drop(ctx, csi, "Ordering", pdf_new_string(ctx, doc, "Identity", 8));
    pdf_dict_puts_drop(ctx, csi, "Supplement", pdf_new_int(ctx, doc, 0));

    // CIDFontType2
    pdf_obj *cidFont = pdf_new_dict(ctx, doc, 7);
    pdf_dict_puts_drop(ctx, cidFont, "Type", pdf_new_name(ctx, doc, "Font"));
    pdf_dict_puts_drop(ctx, cidFont, "Subtype", pdf_new_name(ctx, doc, "CIDFontType2"));
    pdf_dict_puts_drop(ctx, cidFont, "BaseFont", pdf_new_name(ctx, doc, "IBMPlexSansArabic-Regular"));
    pdf_dict_puts_drop(ctx, cidFont, "CIDSystemInfo", csi);
    pdf_dict_puts_drop(ctx, cidFont, "FontDescriptor", fdRef);
    pdf_dict_puts_drop(ctx, cidFont, "DW", pdf_new_int(ctx, doc, 500));
    pdf_dict_puts_drop(ctx, cidFont, "W", wArr);
    pdf_dict_puts_drop(ctx, cidFont, "CIDToGIDMap", pdf_new_name(ctx, doc, "Identity"));
    pdf_obj *cidFontRef = pdf_new_ref(ctx, doc, cidFont);
    pdf_drop_obj(ctx, cidFont);

    // ToUnicode CMap
    std::ostringstream cmap;
    cmap << "/CIDInit /ProcSet findresource begin\n"
         << "12 dict begin\n"
         << "begincmap\n"
         << "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n"
         << "/CMapName /Adobe-Identity-UCS def\n"
         << "/CMapType 2 def\n"
         << "1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n";
    if (!usedGlyphs.empty()) {
        cmap << usedGlyphs.size() << " beginbfchar\n";
        for (const auto &entry : usedGlyphs) {
            char line[64];
            uint32_t u = entry.second.second;
            if (u <= 0xFFFF) {
                snprintf(line, sizeof(line), "<%04X> <%04X>\n", entry.first, u);
            } else {
                uint32_t v = u - 0x10000;
                uint16_t hi = static_cast<uint16_t>(0xD800 | (v >> 10));
                uint16_t lo = static_cast<uint16_t>(0xDC00 | (v & 0x3FF));
                snprintf(line, sizeof(line), "<%04X> <%04X%04X>\n", entry.first, hi, lo);
            }
            cmap << line;
        }
        cmap << "endbfchar\n";
    }
    cmap << "endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n";
    std::string cmapStr = cmap.str();

    pdf_obj *toUniDict = pdf_new_dict(ctx, doc, 1);
    pdf_obj *toUniRef = pdf_new_ref(ctx, doc, toUniDict);
    pdf_drop_obj(ctx, toUniDict);
    fz_buffer *cmapBuf = copyToFzBuffer(ctx, cmapStr.data(), cmapStr.size());
    pdf_update_stream(ctx, doc, toUniRef, cmapBuf, 0);
    fz_drop_buffer(ctx, cmapBuf);

    // Type0 Font dict
    pdf_obj *type0 = pdf_new_dict(ctx, doc, 5);
    pdf_dict_puts_drop(ctx, type0, "Type", pdf_new_name(ctx, doc, "Font"));
    pdf_dict_puts_drop(ctx, type0, "Subtype", pdf_new_name(ctx, doc, "Type0"));
    pdf_dict_puts_drop(ctx, type0, "BaseFont", pdf_new_name(ctx, doc, "IBMPlexSansArabic-Regular"));
    pdf_dict_puts_drop(ctx, type0, "Encoding", pdf_new_name(ctx, doc, "Identity-H"));
    pdf_obj *desc = pdf_new_array(ctx, doc, 1);
    pdf_array_push_drop(ctx, desc, cidFontRef);
    pdf_dict_puts_drop(ctx, type0, "DescendantFonts", desc);
    pdf_dict_puts_drop(ctx, type0, "ToUnicode", toUniRef);
    pdf_obj *type0Ref = pdf_new_ref(ctx, doc, type0);
    pdf_drop_obj(ctx, type0);
    return type0Ref;
}

void buildFreeTextAppearance(
    fz_context *ctx,
    pdf_document *doc,
    pdf_page *page,
    pdf_annot *annot,
    const fz_rect &pdfRectIn,
    const std::string &text,
    const std::string &fontPath,
    float fontSize,
    const float color[3],
    float alpha
) {
    float sz = std::clamp(fontSize, 8.f, 72.f);
    fz_rect box = pdfRectIn;
    float boxW = std::max(80.f, std::fabs(box.x1 - box.x0));
    float pad = 4.f;
    int maxChars = std::max(10, static_cast<int>((boxW - pad * 2.f) / (sz * 0.52f)));
    auto lines = kotoby::wrapUtf8Text(text, maxChars);
    if (lines.empty()) lines.emplace_back("");

    float lineH = sz * 1.45f;
    float neededH = pad * 2.f + lines.size() * lineH;
    float curH = std::fabs(box.y1 - box.y0);
    if (neededH > curH) {
        box.y0 = box.y1 - neededH;
    }

    FT_Library ft = nullptr;
    FT_Face face = nullptr;
    bool useEmbedded = !fontPath.empty() && FT_Init_FreeType(&ft) == 0 && FT_New_Face(ft, fontPath.c_str(), 0, &face) == 0;

    if (useEmbedded) {
        FT_Select_Charmap(face, FT_ENCODING_UNICODE);
        FT_Set_Char_Size(face, 0, 1000 * 64, 72, 72);

        struct LineData {
            std::vector<uint16_t> gids;
            float widthPt;
            bool isRtl;
        };
        std::vector<LineData> lineData;
        std::map<uint16_t, std::pair<int, uint32_t>> usedGlyphs;
        float maxLineW = 0.f;

        for (const auto &ln : lines) {
            bool isRtl = false;
            auto shaped = kotoby::shapeAndReorderLine(ln, &isRtl);
            LineData ld;
            ld.isRtl = isRtl;
            ld.widthPt = 0.f;
            for (const auto &sc : shaped) {
                FT_UInt gid = FT_Get_Char_Index(face, sc.glyphUnicode);
                if (gid == 0 && sc.glyphUnicode != sc.logicalUnicode) {
                    gid = FT_Get_Char_Index(face, sc.logicalUnicode);
                }
                int adv1000 = 500;
                if (gid != 0 && FT_Load_Glyph(face, gid, FT_LOAD_NO_SCALE | FT_LOAD_NO_BITMAP) == 0) {
                    if (face->units_per_EM > 0) {
                        adv1000 = static_cast<int>((static_cast<int64_t>(face->glyph->metrics.horiAdvance) * 1000) / face->units_per_EM);
                    }
                }
                uint16_t g16 = static_cast<uint16_t>(gid);
                ld.gids.push_back(g16);
                ld.widthPt += (adv1000 / 1000.f) * sz;
                if (usedGlyphs.find(g16) == usedGlyphs.end()) {
                    usedGlyphs[g16] = {adv1000, sc.logicalUnicode};
                }
            }
            maxLineW = std::max(maxLineW, ld.widthPt);
            lineData.push_back(std::move(ld));
        }

        if (maxLineW + pad * 2.f > boxW) {
            box.x1 = box.x0 + maxLineW + pad * 2.f;
            boxW = box.x1 - box.x0;
        }

        pdf_obj *fontRef = buildEmbeddedUnicodeFont(ctx, doc, fontPath, usedGlyphs);
        FT_Done_Face(face);
        FT_Done_FreeType(ft);

        if (fontRef) {
            pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_Rect, pdf_new_rect(ctx, doc, &box));
            annot->rect = box;
            annot->pagerect = box;
            fz_transform_rect(&annot->pagerect, &page->ctm);

            // Standard Default Appearance string for external editors (Xodo/Adobe).
            char daBuf[128];
            snprintf(daBuf, sizeof(daBuf), "%.3f %.3f %.3f rg /Helv %.1f Tf", color[0], color[1], color[2], sz);
            pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_DA, pdf_new_string(ctx, doc, daBuf, static_cast<int>(strlen(daBuf))));

            std::string ops;
            ops += "q /GS0 gs\n";
            // Subtle translucent paper-tint background so FreeText stays readable over any page
            ops += "1 1 1 rg ";
            appendFloat(ops, box.x0); ops += " "; appendFloat(ops, box.y0); ops += " ";
            appendFloat(ops, box.x1 - box.x0); ops += " "; appendFloat(ops, box.y1 - box.y0); ops += " re f\n";

            ops += "BT ";
            appendFloat(ops, color[0]); ops += " ";
            appendFloat(ops, color[1]); ops += " ";
            appendFloat(ops, color[2]); ops += " rg /F0 ";
            appendFloat(ops, sz); ops += " Tf\n";
            float curY = box.y1 - pad - sz * 0.92f;
            for (const auto &ld : lineData) {
                float tx = ld.isRtl ? std::max(box.x0 + pad, box.x1 - pad - ld.widthPt) : (box.x0 + pad);
                ops += "1 0 0 1 ";
                appendFloat(ops, tx); ops += " ";
                appendFloat(ops, curY); ops += " Tm <";
                for (uint16_t gid : ld.gids) {
                    char hx[8];
                    snprintf(hx, sizeof(hx), "%04X", gid);
                    ops += hx;
                }
                ops += "> Tj\n";
                curY -= lineH;
            }
            ops += "ET Q\n";
            setApStream(ctx, doc, annot, box, ops, alpha, nullptr, fontRef);
            pdf_drop_obj(ctx, fontRef);
            return;
        }
    } else {
        if (face) FT_Done_Face(face);
        if (ft) FT_Done_FreeType(ft);
    }

    // Fallback: simple Helvetica appearance if embedded font unavailable.
    fz_point pos = pageToPdf(page, {box.x0, box.y0});
    float c[3] = {color[0], color[1], color[2]};
    pdf_set_free_text_details(ctx, doc, annot, &pos, const_cast<char *>(text.c_str()), const_cast<char *>("Helvetica"), sz, c);
}

pdf_annot *findAnnotByObjNum(fz_context *ctx, pdf_page *page, int objNum) {
    for (pdf_annot *a = pdf_first_annot(ctx, page); a != nullptr; a = pdf_next_annot(ctx, page, a)) {
        if (a->obj && pdf_to_num(ctx, a->obj) == objNum) {
            return a;
        }
    }
    return nullptr;
}

void serializeAnnot(fz_context *ctx, pdf_document *doc, pdf_page *page, int pageIndex, pdf_annot *a, CmdResponse &response) {
    int type = fromFzAnnotType(pdf_annot_type(ctx, a));
    if (type == 0) return;
    if (type == ANNOT_TYPE_INK && annotIsHighlighterBlend(ctx, a)) {
        type = ANNOT_TYPE_INK_HIGHLIGHT;
    }

    fz_rect bounds = fz_empty_rect;
    fz_bound_page(ctx, reinterpret_cast<fz_page *>(page), &bounds);

    int objNum = a->obj ? pdf_to_num(ctx, a->obj) : -1;
    fz_point p0 = pageToNorm(bounds, {a->pagerect.x0, a->pagerect.y0});
    fz_point p1 = pageToNorm(bounds, {a->pagerect.x1, a->pagerect.y1});
    float rL = std::min(p0.x, p1.x);
    float rT = std::min(p0.y, p1.y);
    float rR = std::max(p0.x, p1.x);
    float rB = std::max(p0.y, p1.y);

    float color[3] = {1.f, 0.85f, 0.2f};
    pdf_obj *cObj = pdf_dict_get(ctx, a->obj, PDF_NAME_C);
    if (cObj && pdf_array_len(ctx, cObj) >= 3) {
        for (int i = 0; i < 3; ++i) color[i] = pdf_to_real(ctx, pdf_array_get(ctx, cObj, i));
    }

    float opacity = 1.f;
    pdf_obj *caObj = pdf_dict_get(ctx, a->obj, PDF_NAME_CA);
    if (caObj) opacity = pdf_to_real(ctx, caObj);
    else if (type == ANNOT_TYPE_HIGHLIGHT) opacity = 0.45f;

    float borderWidth = 2.f;
    pdf_obj *bsObj = pdf_dict_get(ctx, a->obj, PDF_NAME_BS);
    if (bsObj) {
        pdf_obj *wObj = pdf_dict_get(ctx, bsObj, PDF_NAME_W);
        if (wObj) borderWidth = pdf_to_real(ctx, wObj);
    }

    float fontSize = 14.f;
    pdf_obj *daObj = pdf_dict_get(ctx, a->obj, PDF_NAME_DA);
    if (daObj) {
        std::string da = readPdfUtf8String(ctx, doc, daObj);
        size_t tfPos = da.rfind("Tf");
        if (tfPos != std::string::npos) {
            size_t endNum = tfPos;
            while (endNum > 0 && da[endNum - 1] == ' ') endNum--;
            size_t startNum = endNum;
            while (startNum > 0 && ((da[startNum - 1] >= '0' && da[startNum - 1] <= '9') || da[startNum - 1] == '.')) startNum--;
            if (startNum < endNum) {
                float parsed = static_cast<float>(atof(da.substr(startNum, endNum - startNum).c_str()));
                if (parsed >= 6.f && parsed <= 96.f) fontSize = parsed;
            }
        }
    }

    std::string contents = readPdfUtf8String(ctx, doc, pdf_dict_get(ctx, a->obj, PDF_NAME_Contents));
    std::string author = readPdfUtf8String(ctx, doc, pdf_dict_gets(ctx, a->obj, "T"));
    std::string modDate = readPdfUtf8String(ctx, doc, pdf_dict_gets(ctx, a->obj, "M"));

    // QuadPoints -> normalized rects [l, t, r, b] per quad
    std::vector<float> quadNorm;
    pdf_obj *qpObj = pdf_dict_get(ctx, a->obj, PDF_NAME_QuadPoints);
    if (qpObj) {
        int qLen = pdf_array_len(ctx, qpObj);
        for (int i = 0; i + 7 < qLen; i += 8) {
            float minX = 1e9f, minY = 1e9f, maxX = -1e9f, maxY = -1e9f;
            for (int k = 0; k < 4; ++k) {
                fz_point pdfPt = {
                    pdf_to_real(ctx, pdf_array_get(ctx, qpObj, i + k * 2)),
                    pdf_to_real(ctx, pdf_array_get(ctx, qpObj, i + k * 2 + 1))
                };
                fz_point np = pageToNorm(bounds, pdfToPage(page, pdfPt));
                minX = std::min(minX, np.x); minY = std::min(minY, np.y);
                maxX = std::max(maxX, np.x); maxY = std::max(maxY, np.y);
            }
            quadNorm.push_back(minX); quadNorm.push_back(minY);
            quadNorm.push_back(maxX); quadNorm.push_back(maxY);
        }
    }

    // InkList -> serialized strokes count + (pointCount, x0, y0, ...)
    std::vector<float> inkFlat;
    pdf_obj *inkObj = pdf_dict_get(ctx, a->obj, PDF_NAME_InkList);
    if (inkObj && pdf_is_array(ctx, inkObj)) {
        int sCount = pdf_array_len(ctx, inkObj);
        inkFlat.push_back(static_cast<float>(sCount));
        for (int s = 0; s < sCount; ++s) {
            pdf_obj *arc = pdf_array_get(ctx, inkObj, s);
            int aLen = pdf_array_len(ctx, arc) / 2;
            inkFlat.push_back(static_cast<float>(aLen));
            for (int p = 0; p < aLen; ++p) {
                fz_point pdfPt = {
                    pdf_to_real(ctx, pdf_array_get(ctx, arc, p * 2)),
                    pdf_to_real(ctx, pdf_array_get(ctx, arc, p * 2 + 1))
                };
                fz_point np = pageToNorm(bounds, pdfToPage(page, pdfPt));
                inkFlat.push_back(np.x);
                inkFlat.push_back(np.y);
            }
        }
    }

    response.addInt(static_cast<uint32_t>(objNum));
    response.addInt(static_cast<uint32_t>(pageIndex));
    response.addInt(static_cast<uint32_t>(type));
    float rectArr[4] = {rL, rT, rR, rB};
    response.addFloatArray(4, rectArr, true);
    response.addFloatArray(3, color, true);
    response.addFloat(opacity);
    response.addFloat(borderWidth);
    response.addFloat(fontSize);
    response.addIpcString(contents.c_str(), true);
    response.addIpcString(author.c_str(), true);
    response.addIpcString(modDate.c_str(), true);
    response.addInt(static_cast<uint32_t>(quadNorm.size()));
    if (!quadNorm.empty()) {
        response.addFloatArray(static_cast<int>(quadNorm.size()), quadNorm.data(), true);
    }
    response.addInt(static_cast<uint32_t>(inkFlat.size()));
    if (!inkFlat.empty()) {
        response.addFloatArray(static_cast<int>(inkFlat.size()), inkFlat.data(), true);
    }
}

} // namespace

void MuPdfBridge::invalidatePageCache(uint32_t pageIndex) {
    if (pageIndex >= pageCount) return;
    if (pageLists && pageLists[pageIndex]) {
        fz_try(ctx) { fz_drop_display_list(ctx, pageLists[pageIndex]); } fz_catch(ctx) {}
        pageLists[pageIndex] = nullptr;
    }
    if (pages && pages[pageIndex]) {
        fz_try(ctx) { fz_drop_page(ctx, pages[pageIndex]); } fz_catch(ctx) {}
        pages[pageIndex] = nullptr;
    }
}

void MuPdfBridge::processSetAnnotFont(CmdRequest &request, CmdResponse &response) {
    response.cmd = CMD_RES_PDF_SET_ANNOT_FONT;
    uint8_t *fontPathPtr = nullptr;
    CmdDataIterator iter(request.first);
    if (!iter.getByteArray(&fontPathPtr).isValid() || !fontPathPtr) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }
    annotationFontPath = reinterpret_cast<const char *>(fontPathPtr);
    response.addInt(1);
}

void MuPdfBridge::processPdfMeta(CmdRequest &request, CmdResponse &response) {
    response.cmd = CMD_RES_PDF_META;
    if (!document) {
        response.result = RES_ILLEGAL_STATE;
        return;
    }
    pdf_document *pdf = pdf_specifics(ctx, document);
    std::string title, author, subject;
    if (pdf) {
        fz_try(ctx) {
            pdf_obj *info = pdf_dict_gets(ctx, pdf_trailer(ctx, pdf), "Info");
            if (info) {
                title = readPdfUtf8String(ctx, pdf, pdf_dict_get(ctx, info, PDF_NAME_Title));
                author = readPdfUtf8String(ctx, pdf, pdf_dict_gets(ctx, info, "Author"));
                subject = readPdfUtf8String(ctx, pdf, pdf_dict_gets(ctx, info, "Subject"));
            }
        } fz_catch(ctx) {}
    }
    response.addIpcString(title.c_str(), true);
    response.addIpcString(author.c_str(), true);
    response.addIpcString(subject.c_str(), true);
}

void MuPdfBridge::processGetDirty(CmdRequest &request, CmdResponse &response) {
    response.cmd = CMD_RES_PDF_GET_DIRTY;
    if (!document) {
        response.result = RES_ILLEGAL_STATE;
        return;
    }
    pdf_document *pdf = pdf_specifics(ctx, document);
    if (!pdf) {
        response.addInt(0);
        return;
    }
    response.addInt((pdf->dirty || pdf->xref_altered) ? 1u : 0u);
}

void MuPdfBridge::processGetAnnots(CmdRequest &request, CmdResponse &response) {
    response.cmd = CMD_RES_PDF_GET_ANNOTS;
    if (!document) {
        response.result = RES_ILLEGAL_STATE;
        return;
    }
    uint32_t rawPage = 0;
    if (!CmdDataIterator(request.first).getInt(&rawPage).isValid()) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }
    pdf_document *pdf = pdf_specifics(ctx, document);
    if (!pdf) {
        response.addInt(0);
        return;
    }

    int startPage = (rawPage == 0xFFFFFFFFu) ? 0 : static_cast<int>(rawPage);
    int endPage = (rawPage == 0xFFFFFFFFu) ? static_cast<int>(pageCount) - 1 : static_cast<int>(rawPage);
    if (startPage < 0 || endPage >= static_cast<int>(pageCount) || startPage > endPage) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    std::vector<std::pair<int, pdf_annot *>> found;
    fz_try(ctx) {
        for (int p = startPage; p <= endPage; ++p) {
            pdf_page *page = reinterpret_cast<pdf_page *>(getPage(static_cast<uint32_t>(p), false));
            if (!page) continue;
            for (pdf_annot *a = pdf_first_annot(ctx, page); a != nullptr; a = pdf_next_annot(ctx, page, a)) {
                if (fromFzAnnotType(pdf_annot_type(ctx, a)) != 0) {
                    found.emplace_back(p, a);
                }
            }
        }
        response.addInt(static_cast<uint32_t>(found.size()));
        for (const auto &item : found) {
            pdf_page *page = reinterpret_cast<pdf_page *>(getPage(static_cast<uint32_t>(item.first), false));
            serializeAnnot(ctx, pdf, page, item.first, item.second, response);
        }
    } fz_catch(ctx) {
        LE("processGetAnnots failed: %s", fz_caught_message(ctx));
        response.result = RES_INTERNAL_ERROR;
    }
}

void MuPdfBridge::processAddAnnot(CmdRequest &request, CmdResponse &response) {
    response.cmd = CMD_RES_PDF_ADD_ANNOT;
    if (!document) {
        response.result = RES_ILLEGAL_STATE;
        return;
    }
    pdf_document *pdf = pdf_specifics(ctx, document);
    if (!pdf) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    uint32_t pageIdx = 0, type = 0, quadFloatCount = 0, inkFloatCount = 0;
    float *rectArr = nullptr, *colorArr = nullptr, opacity = 0.5f, borderWidth = 2.f, fontSize = 14.f;
    uint8_t *contentsPtr = nullptr, *authorPtr = nullptr;

    CmdDataIterator iter(request.first);
    iter.getInt(&pageIdx)
        .getInt(&type)
        .getFloatArray(&rectArr, 4)
        .getFloatArray(&colorArr, 3)
        .getFloat(&opacity)
        .getFloat(&borderWidth)
        .getFloat(&fontSize)
        .optionalByteArray(&contentsPtr, nullptr)
        .optionalByteArray(&authorPtr, nullptr)
        .getInt(&quadFloatCount);

    float *quadArr = nullptr;
    if (quadFloatCount > 0) {
        iter.getFloatArray(&quadArr, static_cast<int>(quadFloatCount));
    }
    iter.getInt(&inkFloatCount);
    float *inkArr = nullptr;
    if (inkFloatCount > 0) {
        iter.getFloatArray(&inkArr, static_cast<int>(inkFloatCount));
    }

    fz_annot_type fzType = FZ_ANNOT_TEXT;
    if (!iter.isValid() || pageIdx >= pageCount || !toFzAnnotType(static_cast<int>(type), &fzType)) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    std::string contents = contentsPtr ? reinterpret_cast<const char *>(contentsPtr) : "";
    std::string author = authorPtr ? reinterpret_cast<const char *>(authorPtr) : "Kotoby";
    float color[3] = {colorArr[0], colorArr[1], colorArr[2]};

    fz_try(ctx) {
        pdf_page *page = reinterpret_cast<pdf_page *>(getPage(pageIdx, false));
        if (!page) fz_throw(ctx, FZ_ERROR_GENERIC, "page not found");
        fz_rect bounds = fz_empty_rect;
        fz_bound_page(ctx, reinterpret_cast<fz_page *>(page), &bounds);

        pdf_annot *annot = pdf_create_annot(ctx, pdf, page, fzType);
        if (!annot) fz_throw(ctx, FZ_ERROR_GENERIC, "pdf_create_annot failed");

        setAnnotColor(ctx, pdf, annot->obj, color);
        float effectiveOpacity = (type == ANNOT_TYPE_INK_HIGHLIGHT || type == ANNOT_TYPE_HIGHLIGHT) ? 1.f : std::clamp(opacity, 0.05f, 1.f);
        pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_CA, pdf_new_real(ctx, pdf, effectiveOpacity));
        putPdfUtf8String(ctx, pdf, annot->obj, "T", author);
        std::string date = nowPdfDate();
        pdf_dict_puts_drop(ctx, annot->obj, "M", pdf_new_string(ctx, pdf, date.c_str(), static_cast<int>(date.size())));
        if (!contents.empty()) {
            putPdfUtf8String(ctx, pdf, annot->obj, "Contents", contents);
        }

        if (type == ANNOT_TYPE_HIGHLIGHT || type == ANNOT_TYPE_UNDERLINE || type == ANNOT_TYPE_STRIKEOUT) {
            std::vector<fz_point> pageQuadPts;
            std::vector<fz_point> pdfQuadPts;
            if (quadArr && quadFloatCount >= 4) {
                for (uint32_t i = 0; i + 3 < quadFloatCount; i += 4) {
                    float l = quadArr[i], t = quadArr[i + 1], r = quadArr[i + 2], b = quadArr[i + 3];
                    fz_point tl = normToPage(bounds, l, t);
                    fz_point tr = normToPage(bounds, r, t);
                    fz_point bl = normToPage(bounds, l, b);
                    fz_point br = normToPage(bounds, r, b);
                    pageQuadPts.push_back(tl); pageQuadPts.push_back(tr);
                    pageQuadPts.push_back(bl); pageQuadPts.push_back(br);
                    pdfQuadPts.push_back(pageToPdf(page, tl));
                    pdfQuadPts.push_back(pageToPdf(page, tr));
                    pdfQuadPts.push_back(pageToPdf(page, bl));
                    pdfQuadPts.push_back(pageToPdf(page, br));
                }
            } else {
                float l = rectArr[0], t = rectArr[1], r = rectArr[2], b = rectArr[3];
                fz_point tl = normToPage(bounds, l, t);
                fz_point tr = normToPage(bounds, r, t);
                fz_point bl = normToPage(bounds, l, b);
                fz_point br = normToPage(bounds, r, b);
                pageQuadPts = {tl, tr, bl, br};
                pdfQuadPts = {pageToPdf(page, tl), pageToPdf(page, tr), pageToPdf(page, bl), pageToPdf(page, br)};
            }
            pdf_set_markup_annot_quadpoints(ctx, pdf, annot, pageQuadPts.data(), static_cast<int>(pageQuadPts.size()));
            buildMarkupAppearance(ctx, pdf, page, annot, static_cast<int>(type), pdfQuadPts, color, std::clamp(opacity, 0.05f, 1.f));
        } else if (type == ANNOT_TYPE_TEXT) {
            fz_point pt = normToPage(bounds, rectArr[0], rectArr[1]);
            pdf_set_text_annot_position(ctx, pdf, annot, pt);
            pdf_dict_puts_drop(ctx, annot->obj, "Name", pdf_new_name(ctx, pdf, "Note"));
            buildStickyNoteAppearance(ctx, pdf, annot, color, std::clamp(opacity, 0.1f, 1.f));
        } else if (type == ANNOT_TYPE_INK || type == ANNOT_TYPE_INK_HIGHLIGHT) {
            bool isInkHighlight = (type == ANNOT_TYPE_INK_HIGHLIGHT);
            std::vector<fz_point> flatPagePts;
            std::vector<int> counts;
            std::vector<std::vector<fz_point>> pdfPaths;
            if (inkArr && inkFloatCount >= 1) {
                uint32_t idx = 0;
                int sCount = static_cast<int>(inkArr[idx++]);
                for (int s = 0; s < sCount && idx < inkFloatCount; ++s) {
                    int ptCount = static_cast<int>(inkArr[idx++]);
                    std::vector<fz_point> strokePdf;
                    int pushed = 0;
                    for (int p = 0; p < ptCount && idx + 1 < inkFloatCount; ++p) {
                        float nx = inkArr[idx++];
                        float ny = inkArr[idx++];
                        fz_point pp = normToPage(bounds, nx, ny);
                        flatPagePts.push_back(pp);
                        strokePdf.push_back(pageToPdf(page, pp));
                        pushed++;
                    }
                    if (pushed > 0) {
                        counts.push_back(pushed);
                        pdfPaths.push_back(std::move(strokePdf));
                    }
                }
            }
            if (!counts.empty()) {
                float inkAlpha = isInkHighlight ? 1.f : std::clamp(opacity, 0.1f, 1.f);
                pdf_set_ink_annot_list(ctx, pdf, annot, flatPagePts.data(), counts.data(), static_cast<int>(counts.size()), color, std::max(0.5f, borderWidth));
                buildInkAppearance(ctx, pdf, page, annot, pdfPaths, color, inkAlpha, std::max(0.5f, borderWidth), isInkHighlight);
            }
        } else if (type == ANNOT_TYPE_FREETEXT) {
            fz_point pt0 = pageToPdf(page, normToPage(bounds, rectArr[0], rectArr[1]));
            fz_point pt1 = pageToPdf(page, normToPage(bounds, rectArr[2], rectArr[3]));
            fz_rect pdfRect = {
                std::min(pt0.x, pt1.x), std::min(pt0.y, pt1.y),
                std::max(pt0.x, pt1.x), std::max(pt0.y, pt1.y)
            };
            buildFreeTextAppearance(ctx, pdf, page, annot, pdfRect, contents, annotationFontPath, fontSize, color, std::clamp(opacity, 0.1f, 1.f));
        }

        pdf->dirty = 1;
        int objNum = annot->obj ? pdf_to_num(ctx, annot->obj) : -1;
        invalidatePageCache(pageIdx);
        response.addInt(static_cast<uint32_t>(objNum));
    } fz_catch(ctx) {
        LE("processAddAnnot failed: %s", fz_caught_message(ctx));
        response.result = RES_INTERNAL_ERROR;
    }
}

void MuPdfBridge::processUpdateAnnot(CmdRequest &request, CmdResponse &response) {
    response.cmd = CMD_RES_PDF_UPDATE_ANNOT;
    if (!document) {
        response.result = RES_ILLEGAL_STATE;
        return;
    }
    pdf_document *pdf = pdf_specifics(ctx, document);
    if (!pdf) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    uint32_t pageIdx = 0, objNum = 0;
    float *colorArr = nullptr, opacity = 0.5f, fontSize = 14.f;
    uint8_t *contentsPtr = nullptr;

    CmdDataIterator iter(request.first);
    iter.getInt(&pageIdx)
        .getInt(&objNum)
        .getFloatArray(&colorArr, 3)
        .getFloat(&opacity)
        .getFloat(&fontSize)
        .optionalByteArray(&contentsPtr, nullptr);
    if (!iter.isValid() || pageIdx >= pageCount) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    std::string contents = contentsPtr ? reinterpret_cast<const char *>(contentsPtr) : "";
    float color[3] = {colorArr[0], colorArr[1], colorArr[2]};

    fz_try(ctx) {
        pdf_page *page = reinterpret_cast<pdf_page *>(getPage(pageIdx, false));
        if (!page) fz_throw(ctx, FZ_ERROR_GENERIC, "page not found");
        pdf_annot *annot = findAnnotByObjNum(ctx, page, static_cast<int>(objNum));
        if (!annot) fz_throw(ctx, FZ_ERROR_GENERIC, "annot not found");

        pdf_xref_ensure_incremental_object(ctx, pdf, static_cast<int>(objNum));
        int type = fromFzAnnotType(pdf_annot_type(ctx, annot));
        bool isInkHighlightUpdate = (type == ANNOT_TYPE_INK) && annotIsHighlighterBlend(ctx, annot);
        setAnnotColor(ctx, pdf, annot->obj, color);
        float effectiveOpacity = (isInkHighlightUpdate || type == ANNOT_TYPE_HIGHLIGHT) ? 1.f : std::clamp(opacity, 0.05f, 1.f);
        pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_CA, pdf_new_real(ctx, pdf, effectiveOpacity));
        putPdfUtf8String(ctx, pdf, annot->obj, "Contents", contents);
        std::string date = nowPdfDate();
        pdf_dict_puts_drop(ctx, annot->obj, "M", pdf_new_string(ctx, pdf, date.c_str(), static_cast<int>(date.size())));
        if (type == ANNOT_TYPE_HIGHLIGHT || type == ANNOT_TYPE_UNDERLINE || type == ANNOT_TYPE_STRIKEOUT) {
            pdf_obj *qpObj = pdf_dict_get(ctx, annot->obj, PDF_NAME_QuadPoints);
            std::vector<fz_point> pdfQuads;
            if (qpObj) {
                int len = pdf_array_len(ctx, qpObj);
                for (int i = 0; i + 1 < len; i += 2) {
                    pdfQuads.push_back({
                        pdf_to_real(ctx, pdf_array_get(ctx, qpObj, i)),
                        pdf_to_real(ctx, pdf_array_get(ctx, qpObj, i + 1))
                    });
                }
            }
            buildMarkupAppearance(ctx, pdf, page, annot, type, pdfQuads, color, std::clamp(opacity, 0.05f, 1.f));
        } else if (type == ANNOT_TYPE_TEXT) {
            buildStickyNoteAppearance(ctx, pdf, annot, color, std::clamp(opacity, 0.1f, 1.f));
        } else if (type == ANNOT_TYPE_FREETEXT) {
            buildFreeTextAppearance(ctx, pdf, page, annot, annot->rect, contents, annotationFontPath, fontSize, color, std::clamp(opacity, 0.1f, 1.f));
        } else if (type == ANNOT_TYPE_INK) {
            bool isInkHighlight = annotIsHighlighterBlend(ctx, annot);
            pdf_obj *inkObj = pdf_dict_get(ctx, annot->obj, PDF_NAME_InkList);
            float bw = 2.f;
            pdf_obj *bsObj = pdf_dict_get(ctx, annot->obj, PDF_NAME_BS);
            if (bsObj) {
                pdf_obj *wObj = pdf_dict_get(ctx, bsObj, PDF_NAME_W);
                if (wObj) bw = pdf_to_real(ctx, wObj);
            }
            std::vector<std::vector<fz_point>> pdfPaths;
            if (inkObj && pdf_is_array(ctx, inkObj)) {
                int sCount = pdf_array_len(ctx, inkObj);
                for (int s = 0; s < sCount; ++s) {
                    pdf_obj *arc = pdf_array_get(ctx, inkObj, s);
                    int aLen = pdf_array_len(ctx, arc) / 2;
                    std::vector<fz_point> stroke;
                    for (int p = 0; p < aLen; ++p) {
                        stroke.push_back({
                            pdf_to_real(ctx, pdf_array_get(ctx, arc, p * 2)),
                            pdf_to_real(ctx, pdf_array_get(ctx, arc, p * 2 + 1))
                        });
                    }
                    if (!stroke.empty()) pdfPaths.push_back(std::move(stroke));
                }
            }
            float inkAlpha = isInkHighlight ? 1.f : std::clamp(opacity, 0.1f, 1.f);
            if (isInkHighlight) {
                pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_CA, pdf_new_real(ctx, pdf, 1.f));
            }
            buildInkAppearance(ctx, pdf, page, annot, pdfPaths, color, inkAlpha, std::max(0.5f, bw), isInkHighlight);
        }

        pdf->dirty = 1;
        invalidatePageCache(pageIdx);
        response.addInt(1);
    } fz_catch(ctx) {
        LE("processUpdateAnnot failed: %s", fz_caught_message(ctx));
        response.result = RES_INTERNAL_ERROR;
    }
}

void MuPdfBridge::processDeleteAnnot(CmdRequest &request, CmdResponse &response) {
    response.cmd = CMD_RES_PDF_DELETE_ANNOT;
    if (!document) {
        response.result = RES_ILLEGAL_STATE;
        return;
    }
    pdf_document *pdf = pdf_specifics(ctx, document);
    if (!pdf) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    uint32_t pageIdx = 0, objNum = 0;
    if (!CmdDataIterator(request.first).getInt(&pageIdx).getInt(&objNum).isValid() || pageIdx >= pageCount) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    fz_try(ctx) {
        pdf_page *page = reinterpret_cast<pdf_page *>(getPage(pageIdx, false));
        if (!page) fz_throw(ctx, FZ_ERROR_GENERIC, "page not found");
        pdf_annot *annot = findAnnotByObjNum(ctx, page, static_cast<int>(objNum));
        if (!annot) fz_throw(ctx, FZ_ERROR_GENERIC, "annot not found");
        pdf_delete_annot(ctx, pdf, page, annot);
        pdf->dirty = 1;
        invalidatePageCache(pageIdx);
        response.addInt(1);
    } fz_catch(ctx) {
        LE("processDeleteAnnot failed: %s", fz_caught_message(ctx));
        response.result = RES_INTERNAL_ERROR;
    }
}

void MuPdfBridge::processSavePdf(CmdRequest &request, CmdResponse &response) {
    response.cmd = CMD_RES_PDF_SAVE;
    if (!document) {
        response.result = RES_ILLEGAL_STATE;
        return;
    }
    pdf_document *pdf = pdf_specifics(ctx, document);
    if (!pdf) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    uint8_t *outPathPtr = nullptr;
    uint32_t preferIncremental = 1;
    CmdDataIterator iter(request.first);
    if (!iter.getByteArray(&outPathPtr).getInt(&preferIncremental).isValid() || !outPathPtr) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    std::string outPath = reinterpret_cast<const char *>(outPathPtr);
    // Basic path hygiene: reject path traversal segments.
    if (outPath.empty() || outPath.find("..") != std::string::npos || outPath[0] != '/') {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    bool savedIncrementally = false;
    bool ok = false;

    if (preferIncremental != 0) {
        fz_write_options opts = {0};
        opts.do_incremental = 1;
        opts.do_deflate = 1;
        opts.continue_on_error = 1;
        fz_try(ctx) {
            pdf_write_document(ctx, pdf, const_cast<char *>(outPath.c_str()), &opts);
            savedIncrementally = true;
            ok = true;
        } fz_catch(ctx) {
            LE("Incremental save failed, falling back to full write: %s", fz_caught_message(ctx));
            ok = false;
        }
    }

    if (!ok) {
        fz_write_options opts = {0};
        opts.do_incremental = 0;
        opts.do_deflate = 1;
        opts.do_garbage = 1;
        opts.continue_on_error = 1;
        fz_try(ctx) {
            pdf_write_document(ctx, pdf, const_cast<char *>(outPath.c_str()), &opts);
            savedIncrementally = false;
            ok = true;
        } fz_catch(ctx) {
            LE("Full PDF save failed: %s", fz_caught_message(ctx));
            response.result = RES_INTERNAL_ERROR;
            response.addIpcString(fz_caught_message(ctx), true);
            return;
        }
    }

    pdf->dirty = 0;
    response.addInt(savedIncrementally ? 1u : 0u);
}
