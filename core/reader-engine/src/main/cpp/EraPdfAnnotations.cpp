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
#include <tuple>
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
constexpr int ANNOT_TYPE_SQUIGGLY = 8;
constexpr int ANNOT_TYPE_SQUARE = 9;
constexpr int ANNOT_TYPE_CIRCLE = 10;
constexpr int ANNOT_TYPE_LINE = 11;
constexpr int ANNOT_TYPE_ARROW = 12;

constexpr float KAPPA = 0.5522847498f;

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
        case ANNOT_TYPE_SQUIGGLY: *out = FZ_ANNOT_SQUIGGLY; return true;
        case ANNOT_TYPE_TEXT: *out = FZ_ANNOT_TEXT; return true;
        case ANNOT_TYPE_INK: *out = FZ_ANNOT_INK; return true;
        case ANNOT_TYPE_INK_HIGHLIGHT: *out = FZ_ANNOT_INK; return true;
        case ANNOT_TYPE_FREETEXT: *out = FZ_ANNOT_FREETEXT; return true;
        case ANNOT_TYPE_SQUARE: *out = FZ_ANNOT_SQUARE; return true;
        case ANNOT_TYPE_CIRCLE: *out = FZ_ANNOT_CIRCLE; return true;
        case ANNOT_TYPE_LINE: *out = FZ_ANNOT_LINE; return true;
        case ANNOT_TYPE_ARROW: *out = FZ_ANNOT_LINE; return true;
        default: return false;
    }
}

int fromFzAnnotType(fz_annot_type t) {
    switch (t) {
        case FZ_ANNOT_HIGHLIGHT: return ANNOT_TYPE_HIGHLIGHT;
        case FZ_ANNOT_UNDERLINE: return ANNOT_TYPE_UNDERLINE;
        case FZ_ANNOT_STRIKEOUT: return ANNOT_TYPE_STRIKEOUT;
        case FZ_ANNOT_SQUIGGLY: return ANNOT_TYPE_SQUIGGLY;
        case FZ_ANNOT_TEXT: return ANNOT_TYPE_TEXT;
        case FZ_ANNOT_INK: return ANNOT_TYPE_INK;
        case FZ_ANNOT_FREETEXT: return ANNOT_TYPE_FREETEXT;
        case FZ_ANNOT_SQUARE: return ANNOT_TYPE_SQUARE;
        case FZ_ANNOT_CIRCLE: return ANNOT_TYPE_CIRCLE;
        case FZ_ANNOT_LINE: return ANNOT_TYPE_LINE;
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
    auto bytes = asfara::encodePdfTextString(utf8);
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

void setRgbArray(fz_context *ctx, pdf_document *doc, pdf_obj *dict, const char *key, const float color[3]) {
    pdf_obj *col = pdf_new_array(ctx, doc, 3);
    pdf_array_push_drop(ctx, col, pdf_new_real(ctx, doc, std::clamp(color[0], 0.f, 1.f)));
    pdf_array_push_drop(ctx, col, pdf_new_real(ctx, doc, std::clamp(color[1], 0.f, 1.f)));
    pdf_array_push_drop(ctx, col, pdf_new_real(ctx, doc, std::clamp(color[2], 0.f, 1.f)));
    pdf_dict_puts_drop(ctx, dict, key, col);
}

bool readRgbArray(fz_context *ctx, pdf_obj *obj, float out[3]) {
    if (!obj || !pdf_is_array(ctx, obj) || pdf_array_len(ctx, obj) < 3) return false;
    for (int i = 0; i < 3; ++i) out[i] = std::clamp(pdf_to_real(ctx, pdf_array_get(ctx, obj, i)), 0.f, 1.f);
    return true;
}

void setBorderWidth(fz_context *ctx, pdf_document *doc, pdf_obj *dict, float width) {
    pdf_obj *bs = pdf_new_dict(ctx, doc, 2);
    pdf_dict_puts_drop(ctx, bs, "Type", pdf_new_name(ctx, doc, "Border"));
    pdf_dict_puts_drop(ctx, bs, "W", pdf_new_real(ctx, doc, std::max(0.f, width)));
    pdf_dict_put_drop(ctx, dict, PDF_NAME_BS, bs);
}

float readBorderWidth(fz_context *ctx, pdf_obj *dict, float fallback = 2.f) {
    pdf_obj *bsObj = pdf_dict_get(ctx, dict, PDF_NAME_BS);
    if (bsObj && pdf_is_dict(ctx, bsObj)) {
        pdf_obj *wObj = pdf_dict_get(ctx, bsObj, PDF_NAME_W);
        if (wObj) return std::max(0.f, pdf_to_real(ctx, wObj));
    }
    pdf_obj *borderArr = pdf_dict_gets(ctx, dict, "Border");
    if (borderArr && pdf_is_array(ctx, borderArr) && pdf_array_len(ctx, borderArr) >= 3) {
        return std::max(0.f, pdf_to_real(ctx, pdf_array_get(ctx, borderArr, 2)));
    }
    return fallback;
}

void setFreeTextBorderColor(fz_context *ctx, pdf_document *doc, pdf_obj *annotObj, bool hasBorderColor, const float color[3]) {
    pdf_obj *mk = pdf_dict_gets(ctx, annotObj, "MK");
    if (!hasBorderColor) {
        if (mk && pdf_is_dict(ctx, mk)) {
            pdf_dict_dels(ctx, mk, "BC");
        }
        return;
    }
    if (!mk || !pdf_is_dict(ctx, mk)) {
        mk = pdf_new_dict(ctx, doc, 1);
        pdf_dict_puts_drop(ctx, annotObj, "MK", mk);
    }
    setRgbArray(ctx, doc, mk, "BC", color);
}

bool readFreeTextBorderColor(fz_context *ctx, pdf_obj *annotObj, float out[3]) {
    pdf_obj *mk = pdf_dict_gets(ctx, annotObj, "MK");
    if (!mk || !pdf_is_dict(ctx, mk)) return false;
    return readRgbArray(ctx, pdf_dict_gets(ctx, mk, "BC"), out);
}

void setLineEndpointsPdf(fz_context *ctx, pdf_document *doc, pdf_obj *annotObj, fz_point p0, fz_point p1, bool isArrow) {
    pdf_obj *lArr = pdf_new_array(ctx, doc, 4);
    pdf_array_push_drop(ctx, lArr, pdf_new_real(ctx, doc, p0.x));
    pdf_array_push_drop(ctx, lArr, pdf_new_real(ctx, doc, p0.y));
    pdf_array_push_drop(ctx, lArr, pdf_new_real(ctx, doc, p1.x));
    pdf_array_push_drop(ctx, lArr, pdf_new_real(ctx, doc, p1.y));
    pdf_dict_puts_drop(ctx, annotObj, "L", lArr);

    pdf_obj *leArr = pdf_new_array(ctx, doc, 2);
    pdf_array_push_drop(ctx, leArr, pdf_new_name(ctx, doc, "None"));
    pdf_array_push_drop(ctx, leArr, pdf_new_name(ctx, doc, isArrow ? "OpenArrow" : "None"));
    pdf_dict_puts_drop(ctx, annotObj, "LE", leArr);
}

bool lineHasArrowEnding(fz_context *ctx, pdf_obj *annotObj) {
    pdf_obj *le = pdf_dict_gets(ctx, annotObj, "LE");
    if (!le || !pdf_is_array(ctx, le) || pdf_array_len(ctx, le) < 2) return false;
    for (int i = 0; i < 2; ++i) {
        pdf_obj *it = pdf_array_get(ctx, le, i);
        if (it && pdf_is_name(ctx, it)) {
            const char *nm = pdf_to_name(ctx, it);
            if (nm && (strcmp(nm, "OpenArrow") == 0 || strcmp(nm, "ClosedArrow") == 0 ||
                       strcmp(nm, "ROpenArrow") == 0 || strcmp(nm, "RClosedArrow") == 0)) {
                return true;
            }
        }
    }
    return false;
}

fz_point normToPage(const fz_rect &bounds, float nx, float ny) {
    return {
        bounds.x0 + nx * (bounds.x1 - bounds.x0),
        bounds.y0 + ny * (bounds.y1 - bounds.y0)
    };
}

fz_point pageToNorm(const fz_rect &bounds, fz_point pt) {
    float w = std::max(1e-4f, bounds.x1 - bounds.x0);
    float h = std::max(1e-4f, bounds.y1 - bounds.y0);
    return {(pt.x - bounds.x0) / w, (pt.y - bounds.y0) / h};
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

void putExtGState(
    fz_context *ctx,
    pdf_document *doc,
    pdf_obj *apObj,
    float alpha,
    const char *blendMode,
    pdf_obj *smaskDict = nullptr
) {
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
    pdf_obj *gs = pdf_new_dict(ctx, doc, 5);
    pdf_dict_puts_drop(ctx, gs, "Type", pdf_new_name(ctx, doc, "ExtGState"));
    pdf_dict_puts_drop(ctx, gs, "ca", pdf_new_real(ctx, doc, alpha));
    pdf_dict_puts_drop(ctx, gs, "CA", pdf_new_real(ctx, doc, alpha));
    if (blendMode && blendMode[0] != '\0') {
        pdf_dict_puts_drop(ctx, gs, "BM", pdf_new_name(ctx, doc, blendMode));
    }
    if (smaskDict) {
        pdf_dict_puts_drop(ctx, gs, "SMask", smaskDict);
    }
    pdf_dict_puts_drop(ctx, gsDict, "GS0", gs);
}

void setApStream(
    fz_context *ctx,
    pdf_document *doc,
    pdf_annot *annot,
    const fz_rect &pdfBbox,
    const std::string &ops,
    float alpha,
    const char *blendMode = nullptr,
    pdf_obj *fontDictOrNull = nullptr,
    pdf_obj *smaskDict = nullptr,
    bool transparencyGroup = false
) {
    fz_matrix identity = fz_identity;
    pdf_obj *apObj = pdf_new_xobject(ctx, doc, &pdfBbox, &identity);
    putExtGState(ctx, doc, apObj, alpha, blendMode, smaskDict);
    if (transparencyGroup) {
        pdf_obj *group = pdf_new_dict(ctx, doc, 3);
        pdf_dict_puts_drop(ctx, group, "Type", pdf_new_name(ctx, doc, "Group"));
        pdf_dict_puts_drop(ctx, group, "S", pdf_new_name(ctx, doc, "Transparency"));
        pdf_dict_puts_drop(ctx, group, "CS", pdf_new_name(ctx, doc, "DeviceRGB"));
        pdf_dict_puts_drop(ctx, apObj, "Group", group);
    }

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

void setAnnotRect(fz_context *ctx, pdf_document *doc, pdf_page *page, pdf_annot *annot, const fz_rect &bbox) {
    pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_Rect, pdf_new_rect(ctx, doc, &bbox));
    annot->rect = bbox;
    annot->pagerect = bbox;
    fz_transform_rect(&annot->pagerect, &page->ctm);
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
    setAnnotRect(ctx, doc, page, annot, bbox);

    std::string ops;
    ops += "q /GS0 gs ";
    if (type == ANNOT_TYPE_HIGHLIGHT) {
        appendFloat(ops, color[0]); ops += " ";
        appendFloat(ops, color[1]); ops += " ";
        appendFloat(ops, color[2]); ops += " rg\n";
        for (size_t i = 0; i + 3 < pdfQuads.size(); i += 4) {
            const auto &tl = pdfQuads[i];
            const auto &tr = pdfQuads[i + 1];
            const auto &bl = pdfQuads[i + 2];
            const auto &br = pdfQuads[i + 3];
            appendFloat(ops, bl.x); ops += " "; appendFloat(ops, bl.y); ops += " m ";
            appendFloat(ops, br.x); ops += " "; appendFloat(ops, br.y); ops += " l ";
            appendFloat(ops, tr.x); ops += " "; appendFloat(ops, tr.y); ops += " l ";
            appendFloat(ops, tl.x); ops += " "; appendFloat(ops, tl.y); ops += " l h f\n";
        }
    } else if (type == ANNOT_TYPE_SQUIGGLY) {
        appendFloat(ops, color[0]); ops += " ";
        appendFloat(ops, color[1]); ops += " ";
        appendFloat(ops, color[2]); ops += " RG 1 J 1 j\n";
        for (size_t i = 0; i + 3 < pdfQuads.size(); i += 4) {
            const auto &tl = pdfQuads[i];
            const auto &tr = pdfQuads[i + 1];
            const auto &bl = pdfQuads[i + 2];
            const auto &br = pdfQuads[i + 3];
            float h = std::max(5.f, std::hypot(tl.x - bl.x, tl.y - bl.y));
            float lw = std::clamp(h * 0.065f, 0.7f, 1.8f);
            float amp = std::clamp(h * 0.09f, 1.1f, 2.5f);
            float dx = br.x - bl.x;
            float dy = br.y - bl.y;
            float len = std::max(1.f, std::hypot(dx, dy));
            float ux = dx / len, uy = dy / len;
            float nx = (tl.x - bl.x) / h, ny = (tl.y - bl.y) / h;
            float step = std::max(2.2f, amp * 1.9f);
            int segs = std::max(2, static_cast<int>(len / step));
            float actualStep = len / segs;

            appendFloat(ops, lw); ops += " w ";
            float baseOff = h * 0.1f;
            float sx = bl.x + nx * baseOff;
            float sy = bl.y + ny * baseOff;
            appendFloat(ops, sx); ops += " "; appendFloat(ops, sy); ops += " m ";
            for (int s = 1; s <= segs; ++s) {
                float dist = s * actualStep;
                float wave = (s % 2 == 1) ? amp : -amp * 0.6f;
                float px = bl.x + ux * dist + nx * (baseOff + wave);
                float py = bl.y + uy * dist + ny * (baseOff + wave);
                appendFloat(ops, px); ops += " "; appendFloat(ops, py); ops += " l ";
            }
            ops += "S\n";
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
    // Always Darken at 100% opacity for highlights so overlaps never darken while black text stays crisp.
    const bool isHighlight = (type == ANNOT_TYPE_HIGHLIGHT);
    setApStream(ctx, doc, annot, bbox, ops, isHighlight ? 1.f : alpha, isHighlight ? "Darken" : nullptr);
}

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

// Writes smooth quadratic-to-cubic Bezier curve operators for natural ink strokes.
void appendSmoothStrokeOps(std::string &ops, const std::vector<fz_point> &stroke) {
    if (stroke.empty()) return;
    appendFloat(ops, stroke[0].x); ops += " "; appendFloat(ops, stroke[0].y); ops += " m\n";
    if (stroke.size() == 1) {
        appendFloat(ops, stroke[0].x + 0.1f); ops += " "; appendFloat(ops, stroke[0].y + 0.1f); ops += " l\n";
        return;
    }
    if (stroke.size() == 2) {
        appendFloat(ops, stroke[1].x); ops += " "; appendFloat(ops, stroke[1].y); ops += " l\n";
        return;
    }
    fz_point prev = stroke[0];
    for (size_t i = 1; i + 1 < stroke.size(); ++i) {
        fz_point ctrl = stroke[i];
        fz_point mid = {(stroke[i].x + stroke[i + 1].x) * 0.5f, (stroke[i].y + stroke[i + 1].y) * 0.5f};
        // Exact elevation of quadratic (prev, ctrl, mid) to cubic (prev, c1, c2, mid)
        fz_point c1 = {prev.x + (2.f / 3.f) * (ctrl.x - prev.x), prev.y + (2.f / 3.f) * (ctrl.y - prev.y)};
        fz_point c2 = {mid.x + (2.f / 3.f) * (ctrl.x - mid.x), mid.y + (2.f / 3.f) * (ctrl.y - mid.y)};
        appendFloat(ops, c1.x); ops += " "; appendFloat(ops, c1.y); ops += " ";
        appendFloat(ops, c2.x); ops += " "; appendFloat(ops, c2.y); ops += " ";
        appendFloat(ops, mid.x); ops += " "; appendFloat(ops, mid.y); ops += " c\n";
        prev = mid;
    }
    const fz_point &last = stroke.back();
    appendFloat(ops, last.x); ops += " "; appendFloat(ops, last.y); ops += " l\n";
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
    setAnnotRect(ctx, doc, page, annot, bbox);

    std::string ops;
    ops += "q /GS0 gs 1 J 1 j ";
    appendFloat(ops, thickness); ops += " w ";
    appendFloat(ops, color[0]); ops += " ";
    appendFloat(ops, color[1]); ops += " ";
    appendFloat(ops, color[2]); ops += " RG\n";
    for (const auto &stroke : pdfPaths) {
        appendSmoothStrokeOps(ops, stroke);
        ops += "S\n";
    }
    ops += "Q\n";
    // Always Darken at 100% opacity for freehand highlighters.
    setApStream(ctx, doc, annot, bbox, ops, isHighlighter ? 1.f : alpha, isHighlighter ? "Darken" : nullptr);
}

fz_rect insetShapeRectByRD(fz_context *ctx, pdf_obj *annotObj, const fz_rect &pdfRect) {
    pdf_obj *rd = pdf_dict_gets(ctx, annotObj, "RD");
    if (!rd || !pdf_is_array(ctx, rd) || pdf_array_len(ctx, rd) < 4) return pdfRect;
    float dl = std::max(0.f, pdf_to_real(ctx, pdf_array_get(ctx, rd, 0)));
    float db = std::max(0.f, pdf_to_real(ctx, pdf_array_get(ctx, rd, 1)));
    float dr = std::max(0.f, pdf_to_real(ctx, pdf_array_get(ctx, rd, 2)));
    float dt = std::max(0.f, pdf_to_real(ctx, pdf_array_get(ctx, rd, 3)));
    fz_rect out = {
        std::min(pdfRect.x0, pdfRect.x1) + dl,
        std::min(pdfRect.y0, pdfRect.y1) + db,
        std::max(pdfRect.x0, pdfRect.x1) - dr,
        std::max(pdfRect.y0, pdfRect.y1) - dt
    };
    if (out.x1 <= out.x0 || out.y1 <= out.y0) return pdfRect;
    return out;
}

// Format of /AsfaraErase flat array: [strokeCount, rx, ry, ptCount, u0, v0, ..., rx, ry, ptCount, ...]
// where (u, v) and (rx, ry) are shape-local [0..1] coordinates relative to the shape's logical page rect.
std::vector<float> readEraseMaskFlat(fz_context *ctx, pdf_obj *annotObj) {
    std::vector<float> out;
    pdf_obj *arr = pdf_dict_gets(ctx, annotObj, "AsfaraErase");
    if (!arr || !pdf_is_array(ctx, arr)) return out;
    int len = pdf_array_len(ctx, arr);
    out.reserve(len);
    for (int i = 0; i < len; ++i) {
        out.push_back(pdf_to_real(ctx, pdf_array_get(ctx, arr, i)));
    }
    return out;
}

void writeEraseMaskFlat(fz_context *ctx, pdf_document *doc, pdf_obj *annotObj, const float *data, uint32_t count) {
    if (!data || count == 0) {
        pdf_dict_dels(ctx, annotObj, "AsfaraErase");
        return;
    }
    pdf_obj *arr = pdf_new_array(ctx, doc, static_cast<int>(count));
    for (uint32_t i = 0; i < count; ++i) {
        pdf_array_push_drop(ctx, arr, pdf_new_real(ctx, doc, data[i]));
    }
    pdf_dict_puts_drop(ctx, annotObj, "AsfaraErase", arr);
}

pdf_obj *buildEraseSoftMaskDict(
    fz_context *ctx,
    pdf_document *doc,
    pdf_page *page,
    const fz_rect &pdfBbox,
    const fz_rect &logicalPdfRect,
    const std::vector<float> &maskFlat
) {
    if (maskFlat.size() < 4) return nullptr;
    size_t idx = 0;
    int sCount = static_cast<int>(maskFlat[idx++]);
    if (sCount <= 0) return nullptr;

    // Work in page coordinates matching Kotlin's top-left (u, v) convention, then transform back to PDF space.
    fz_rect logicalPageRect = logicalPdfRect;
    fz_transform_rect(&logicalPageRect, &page->ctm);
    float pageW = std::max(1.f, std::fabs(logicalPageRect.x1 - logicalPageRect.x0));
    float pageH = std::max(1.f, std::fabs(logicalPageRect.y1 - logicalPageRect.y0));
    float px0 = std::min(logicalPageRect.x0, logicalPageRect.x1);
    float py0 = std::min(logicalPageRect.y0, logicalPageRect.y1);

    std::string maskOps;
    maskOps += "q\n1 g\n";
    float bw = std::max(1.f, pdfBbox.x1 - pdfBbox.x0);
    float bh = std::max(1.f, pdfBbox.y1 - pdfBbox.y0);
    appendFloat(maskOps, pdfBbox.x0); maskOps += " ";
    appendFloat(maskOps, pdfBbox.y0); maskOps += " ";
    appendFloat(maskOps, bw); maskOps += " ";
    appendFloat(maskOps, bh); maskOps += " re f\n";
    maskOps += "0 g 0 G 1 J 1 j\n";

    bool drewAny = false;
    for (int s = 0; s < sCount && idx + 2 < maskFlat.size(); ++s) {
        float rxLocal = std::max(0.001f, maskFlat[idx++]);
        float ryLocal = std::max(0.001f, maskFlat[idx++]);
        int ptCount = static_cast<int>(maskFlat[idx++]);
        if (ptCount <= 0 || idx + static_cast<size_t>(ptCount) * 2 > maskFlat.size()) break;

        std::vector<fz_point> pts;
        pts.reserve(static_cast<size_t>(ptCount));
        for (int p = 0; p < ptCount; ++p) {
            float u = maskFlat[idx++];
            float v = maskFlat[idx++];
            pts.push_back(pageToPdf(page, {px0 + u * pageW, py0 + v * pageH}));
        }
        float lw = std::max(1.f, rxLocal * pageW + ryLocal * pageH);
        appendFloat(maskOps, lw); maskOps += " w\n";
        appendSmoothStrokeOps(maskOps, pts);
        maskOps += "S\n";
        drewAny = true;
    }
    maskOps += "Q\n";
    if (!drewAny) return nullptr;

    fz_matrix identity = fz_identity;
    pdf_obj *maskXObj = pdf_new_xobject(ctx, doc, &pdfBbox, &identity);
    pdf_obj *group = pdf_new_dict(ctx, doc, 3);
    pdf_dict_puts_drop(ctx, group, "Type", pdf_new_name(ctx, doc, "Group"));
    pdf_dict_puts_drop(ctx, group, "S", pdf_new_name(ctx, doc, "Transparency"));
    pdf_dict_puts_drop(ctx, group, "CS", pdf_new_name(ctx, doc, "DeviceGray"));
    pdf_dict_puts_drop(ctx, maskXObj, "Group", group);

    fz_buffer *buf = copyToFzBuffer(ctx, maskOps.data(), maskOps.size());
    fz_try(ctx) {
        pdf_update_stream(ctx, doc, maskXObj, buf, 0);
    } fz_always(ctx) {
        fz_drop_buffer(ctx, buf);
    } fz_catch(ctx) {
        pdf_drop_obj(ctx, maskXObj);
        fz_rethrow(ctx);
    }

    pdf_obj *smask = pdf_new_dict(ctx, doc, 4);
    pdf_dict_puts_drop(ctx, smask, "Type", pdf_new_name(ctx, doc, "Mask"));
    pdf_dict_puts_drop(ctx, smask, "S", pdf_new_name(ctx, doc, "Luminosity"));
    pdf_dict_puts_drop(ctx, smask, "G", maskXObj);
    pdf_obj *bc = pdf_new_array(ctx, doc, 1);
    pdf_array_push_drop(ctx, bc, pdf_new_real(ctx, doc, 1.f));
    pdf_dict_puts_drop(ctx, smask, "BC", bc);
    return smask;
}

void buildShapeAppearance(
    fz_context *ctx,
    pdf_document *doc,
    pdf_page *page,
    pdf_annot *annot,
    int type,
    const fz_rect &pdfRectIn,
    const float strokeColor[3],
    bool hasFill,
    const float fillColor[3],
    float alpha,
    float borderWidth
) {
    float lw = std::max(0.5f, borderWidth);
    float halfPad = lw * 0.5f + 0.5f;
    // Draw the shape stroke centered directly on pdfRectIn to match Canvas preview and Ink conversion 1:1.
    float x = std::min(pdfRectIn.x0, pdfRectIn.x1);
    float y = std::min(pdfRectIn.y0, pdfRectIn.y1);
    float w = std::max(2.f, std::fabs(pdfRectIn.x1 - pdfRectIn.x0));
    float h = std::max(2.f, std::fabs(pdfRectIn.y1 - pdfRectIn.y0));
    fz_rect bbox = {
        x - halfPad,
        y - halfPad,
        x + w + halfPad,
        y + h + halfPad
    };
    setAnnotRect(ctx, doc, page, annot, bbox);
    pdf_obj *rdArr = pdf_new_array(ctx, doc, 4);
    for (int i = 0; i < 4; ++i) pdf_array_push_drop(ctx, rdArr, pdf_new_real(ctx, doc, halfPad));
    pdf_dict_puts_drop(ctx, annot->obj, "RD", rdArr);

    std::string ops;
    ops += "q /GS0 gs 1 J 1 j ";
    appendFloat(ops, lw); ops += " w ";
    appendFloat(ops, strokeColor[0]); ops += " ";
    appendFloat(ops, strokeColor[1]); ops += " ";
    appendFloat(ops, strokeColor[2]); ops += " RG ";
    if (hasFill) {
        appendFloat(ops, fillColor[0]); ops += " ";
        appendFloat(ops, fillColor[1]); ops += " ";
        appendFloat(ops, fillColor[2]); ops += " rg ";
    }
    if (type == ANNOT_TYPE_SQUARE) {
        appendFloat(ops, x); ops += " "; appendFloat(ops, y); ops += " ";
        appendFloat(ops, w); ops += " "; appendFloat(ops, h); ops += " re ";
        ops += hasFill ? "B\n" : "S\n";
    } else {
        // Exact 4-segment cubic Bezier ellipse
        float cx = x + w * 0.5f;
        float cy = y + h * 0.5f;
        float rx = w * 0.5f;
        float ry = h * 0.5f;
        float ox = rx * KAPPA;
        float oy = ry * KAPPA;
        appendFloat(ops, cx + rx); ops += " "; appendFloat(ops, cy); ops += " m\n";
        appendFloat(ops, cx + rx); ops += " "; appendFloat(ops, cy + oy); ops += " ";
        appendFloat(ops, cx + ox); ops += " "; appendFloat(ops, cy + ry); ops += " ";
        appendFloat(ops, cx); ops += " "; appendFloat(ops, cy + ry); ops += " c\n";
        appendFloat(ops, cx - ox); ops += " "; appendFloat(ops, cy + ry); ops += " ";
        appendFloat(ops, cx - rx); ops += " "; appendFloat(ops, cy + oy); ops += " ";
        appendFloat(ops, cx - rx); ops += " "; appendFloat(ops, cy); ops += " c\n";
        appendFloat(ops, cx - rx); ops += " "; appendFloat(ops, cy - oy); ops += " ";
        appendFloat(ops, cx - ox); ops += " "; appendFloat(ops, cy - ry); ops += " ";
        appendFloat(ops, cx); ops += " "; appendFloat(ops, cy - ry); ops += " c\n";
        appendFloat(ops, cx + ox); ops += " "; appendFloat(ops, cy - ry); ops += " ";
        appendFloat(ops, cx + rx); ops += " "; appendFloat(ops, cy - oy); ops += " ";
        appendFloat(ops, cx + rx); ops += " "; appendFloat(ops, cy); ops += " c h ";
        ops += hasFill ? "B\n" : "S\n";
    }
    ops += "Q\n";
    fz_rect logicalPdfRect = {x, y, x + w, y + h};
    std::vector<float> maskFlat = readEraseMaskFlat(ctx, annot->obj);
    pdf_obj *smaskDict = maskFlat.empty() ? nullptr : buildEraseSoftMaskDict(ctx, doc, page, bbox, logicalPdfRect, maskFlat);
    setApStream(
        ctx, doc, annot, bbox, ops, std::clamp(alpha, 0.05f, 1.f),
        nullptr, nullptr, smaskDict, smaskDict != nullptr
    );
}

void buildLineAppearance(
    fz_context *ctx,
    pdf_document *doc,
    pdf_page *page,
    pdf_annot *annot,
    fz_point p0,
    fz_point p1,
    bool isArrow,
    const float color[3],
    float alpha,
    float borderWidth
) {
    float lw = std::max(0.5f, borderWidth);
    float headLen = isArrow ? std::clamp(lw * 4.5f, 9.f, 26.f) : 0.f;
    float pad = lw + headLen + 2.f;
    fz_rect bbox = {
        std::min(p0.x, p1.x) - pad,
        std::min(p0.y, p1.y) - pad,
        std::max(p0.x, p1.x) + pad,
        std::max(p0.y, p1.y) + pad
    };
    setAnnotRect(ctx, doc, page, annot, bbox);

    std::string ops;
    ops += "q /GS0 gs 1 J 1 j ";
    appendFloat(ops, lw); ops += " w ";
    appendFloat(ops, color[0]); ops += " ";
    appendFloat(ops, color[1]); ops += " ";
    appendFloat(ops, color[2]); ops += " RG\n";
    appendFloat(ops, p0.x); ops += " "; appendFloat(ops, p0.y); ops += " m ";
    appendFloat(ops, p1.x); ops += " "; appendFloat(ops, p1.y); ops += " l S\n";

    if (isArrow) {
        float dx = p1.x - p0.x;
        float dy = p1.y - p0.y;
        float len = std::hypot(dx, dy);
        if (len > 1.f) {
            float angle = atan2f(dy, dx);
            constexpr float spread = 0.488692f; // ~28 deg
            float wx1 = p1.x - headLen * cosf(angle - spread);
            float wy1 = p1.y - headLen * sinf(angle - spread);
            float wx2 = p1.x - headLen * cosf(angle + spread);
            float wy2 = p1.y - headLen * sinf(angle + spread);
            appendFloat(ops, wx1); ops += " "; appendFloat(ops, wy1); ops += " m ";
            appendFloat(ops, p1.x); ops += " "; appendFloat(ops, p1.y); ops += " l ";
            appendFloat(ops, wx2); ops += " "; appendFloat(ops, wy2); ops += " l S\n";
        }
    }
    ops += "Q\n";
    setApStream(ctx, doc, annot, bbox, ops, std::clamp(alpha, 0.05f, 1.f), nullptr);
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
    float r = w * 0.16f;
    appendFloat(ops, x + r); ops += " "; appendFloat(ops, y + h * 0.2f); ops += " m ";
    appendFloat(ops, x + w - r); ops += " "; appendFloat(ops, y + h * 0.2f); ops += " l ";
    appendFloat(ops, x + w - r); ops += " "; appendFloat(ops, y + h - r); ops += " l ";
    appendFloat(ops, x + r); ops += " "; appendFloat(ops, y + h - r); ops += " l h B\n";
    appendFloat(ops, x + w * 0.28f); ops += " "; appendFloat(ops, y + h * 0.62f); ops += " m ";
    appendFloat(ops, x + w * 0.72f); ops += " "; appendFloat(ops, y + h * 0.62f); ops += " l S\n";
    appendFloat(ops, x + w * 0.28f); ops += " "; appendFloat(ops, y + h * 0.44f); ops += " m ";
    appendFloat(ops, x + w * 0.62f); ops += " "; appendFloat(ops, y + h * 0.44f); ops += " l S\n";
    ops += "Q\n";
    setApStream(ctx, doc, annot, bbox, ops, alpha, nullptr);
}

std::vector<uint8_t> readFileBytes(const std::string &path) {
    static std::map<std::string, std::vector<uint8_t>> cache;
    auto it = cache.find(path);
    if (it != cache.end()) return it->second;
    std::ifstream ifs(path, std::ios::binary | std::ios::ate);
    if (!ifs) return {};
    std::streamsize sz = ifs.tellg();
    if (sz <= 0 || sz > 8 * 1024 * 1024) return {};
    std::vector<uint8_t> buf(static_cast<size_t>(sz));
    ifs.seekg(0, std::ios::beg);
    if (!ifs.read(reinterpret_cast<char *>(buf.data()), sz)) return {};
    cache[path] = buf;
    return buf;
}

pdf_obj *getOrCreateArabicFontDescriptor(
    fz_context *ctx,
    pdf_document *doc,
    const std::string &fontPath
) {
    // Reuse a single embedded FontDescriptor/FontFile2 per PDF document so adding multiple
    // Arabic FreeText annotations does not duplicate the full TTF stream inside the file.
    pdf_obj *root = pdf_dict_gets(ctx, pdf_trailer(ctx, doc), "Root");
    if (root && pdf_is_dict(ctx, root)) {
        pdf_obj *existingFd = pdf_dict_gets(ctx, root, "AsfaraArabicFD");
        if (existingFd && pdf_is_dict(ctx, existingFd) && pdf_dict_gets(ctx, existingFd, "FontFile2")) {
            return pdf_keep_obj(ctx, existingFd);
        }
    }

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

    if (root && pdf_is_dict(ctx, root)) {
        int rootNum = pdf_to_num(ctx, root);
        if (rootNum > 0) pdf_xref_ensure_incremental_object(ctx, doc, rootNum);
        pdf_dict_puts_drop(ctx, root, "AsfaraArabicFD", pdf_keep_obj(ctx, fdRef));
    }
    return fdRef;
}

pdf_obj *buildEmbeddedUnicodeFont(
    fz_context *ctx,
    pdf_document *doc,
    const std::string &fontPath,
    const std::map<uint16_t, std::tuple<int, uint32_t, uint32_t>> &usedGlyphs
) {
    pdf_obj *fdRef = getOrCreateArabicFontDescriptor(ctx, doc, fontPath);
    if (!fdRef) return nullptr;

    pdf_obj *wArr = pdf_new_array(ctx, doc, static_cast<int>(usedGlyphs.size() * 2));
    for (const auto &entry : usedGlyphs) {
        pdf_array_push_drop(ctx, wArr, pdf_new_int(ctx, doc, entry.first));
        pdf_obj *single = pdf_new_array(ctx, doc, 1);
        pdf_array_push_drop(ctx, single, pdf_new_int(ctx, doc, std::get<0>(entry.second)));
        pdf_array_push_drop(ctx, wArr, single);
    }

    pdf_obj *csi = pdf_new_dict(ctx, doc, 3);
    pdf_dict_puts_drop(ctx, csi, "Registry", pdf_new_string(ctx, doc, "Adobe", 5));
    pdf_dict_puts_drop(ctx, csi, "Ordering", pdf_new_string(ctx, doc, "Identity", 8));
    pdf_dict_puts_drop(ctx, csi, "Supplement", pdf_new_int(ctx, doc, 0));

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

    std::ostringstream cmap;
    cmap << "/CIDInit /ProcSet findresource begin\n"
         << "12 dict begin\n"
         << "begincmap\n"
         << "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n"
         << "/CMapName /Adobe-Identity-UCS def\n"
         << "/CMapType 2 def\n"
         << "1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n";
    auto appendUtf16Hex = [&](uint32_t u) {
        char buf[16];
        if (u <= 0xFFFF) {
            snprintf(buf, sizeof(buf), "%04X", u);
        } else {
            uint32_t v = u - 0x10000;
            uint16_t hi = static_cast<uint16_t>(0xD800 | (v >> 10));
            uint16_t lo = static_cast<uint16_t>(0xDC00 | (v & 0x3FF));
            snprintf(buf, sizeof(buf), "%04X%04X", hi, lo);
        }
        cmap << buf;
    };
    if (!usedGlyphs.empty()) {
        cmap << usedGlyphs.size() << " beginbfchar\n";
        for (const auto &entry : usedGlyphs) {
            char gidBuf[16];
            snprintf(gidBuf, sizeof(gidBuf), "<%04X> <", entry.first);
            cmap << gidBuf;
            appendUtf16Hex(std::get<1>(entry.second));
            uint32_t u2 = std::get<2>(entry.second);
            if (u2 != 0) appendUtf16Hex(u2);
            cmap << ">\n";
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
    const float textColor[3],
    bool hasFill,
    const float fillColor[3],
    bool hasBorder,
    const float borderColor[3],
    float borderWidth,
    int quadding, // 0=Left, 1=Center, 2=Right
    float alpha
) {
    float sz = std::clamp(fontSize, 8.f, 72.f);
    // Lay out FreeText in upright display page space so rotated PDF pages (/Rotate 90/180/270) render text upright.
    fz_rect pageBox = pdfRectIn;
    fz_transform_rect(&pageBox, &page->ctm);
    if (pageBox.x1 < pageBox.x0) std::swap(pageBox.x0, pageBox.x1);
    if (pageBox.y1 < pageBox.y0) std::swap(pageBox.y0, pageBox.y1);
    float boxW = std::max(72.f, pageBox.x1 - pageBox.x0);
    float pad = hasBorder ? std::max(5.f, borderWidth + 3.f) : 4.f;
    float lineH = sz * 1.45f;

    FT_Library ft = nullptr;
    FT_Face face = nullptr;
    bool useEmbedded = !fontPath.empty() && FT_Init_FreeType(&ft) == 0 && FT_New_Face(ft, fontPath.c_str(), 0, &face) == 0;

    if (useEmbedded) {
        FT_Select_Charmap(face, FT_ENCODING_UNICODE);
        FT_Set_Char_Size(face, 0, 1000 * 64, 72, 72);

        auto measureCodepointPt = [&](uint32_t cp) -> float {
            FT_UInt gid = FT_Get_Char_Index(face, cp);
            int adv1000 = 500;
            if (gid != 0 && FT_Load_Glyph(face, gid, FT_LOAD_NO_SCALE | FT_LOAD_NO_BITMAP) == 0 && face->units_per_EM > 0) {
                adv1000 = static_cast<int>((static_cast<int64_t>(face->glyph->metrics.horiAdvance) * 1000) / face->units_per_EM);
            }
            return (adv1000 / 1000.f) * sz;
        };
        auto lines = asfara::wrapUtf8TextByWidth(text, std::max(24.f, boxW - pad * 2.f), measureCodepointPt);
        if (lines.empty()) lines.emplace_back("");

        struct LineData {
            std::vector<uint16_t> gids;
            float widthPt;
            bool isRtl;
        };
        std::vector<LineData> lineData;
        std::map<uint16_t, std::tuple<int, uint32_t, uint32_t>> usedGlyphs;
        float maxLineW = 0.f;

        for (const auto &ln : lines) {
            bool isRtl = false;
            auto shaped = asfara::shapeAndReorderLine(ln, &isRtl);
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
                    usedGlyphs[g16] = {adv1000, sc.logicalUnicode, sc.logicalSecond};
                }
            }
            maxLineW = std::max(maxLineW, ld.widthPt);
            lineData.push_back(std::move(ld));
        }

        if (maxLineW + pad * 2.f > boxW) {
            pageBox.x1 = pageBox.x0 + maxLineW + pad * 2.f;
            boxW = pageBox.x1 - pageBox.x0;
        }
        float neededH = pad * 2.f + lines.size() * lineH;
        float curH = pageBox.y1 - pageBox.y0;
        if (neededH > curH) {
            pageBox.y1 = pageBox.y0 + neededH;
        }

        fz_matrix invCtm;
        fz_invert_matrix(&invCtm, &page->ctm);
        fz_rect pdfBox = pageBox;
        fz_transform_rect(&pdfBox, &invCtm);
        if (pdfBox.x1 < pdfBox.x0) std::swap(pdfBox.x0, pdfBox.x1);
        if (pdfBox.y1 < pdfBox.y0) std::swap(pdfBox.y0, pdfBox.y1);

        pdf_obj *fontRef = buildEmbeddedUnicodeFont(ctx, doc, fontPath, usedGlyphs);
        FT_Done_Face(face);
        FT_Done_FreeType(ft);

        if (fontRef) {
            setAnnotRect(ctx, doc, page, annot, pdfBox);
            pdf_dict_puts_drop(ctx, annot->obj, "Q", pdf_new_int(ctx, doc, std::clamp(quadding, 0, 2)));

            char daBuf[128];
            snprintf(daBuf, sizeof(daBuf), "%.3f %.3f %.3f rg /Helv %.1f Tf", textColor[0], textColor[1], textColor[2], sz);
            pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_DA, pdf_new_string(ctx, doc, daBuf, static_cast<int>(strlen(daBuf))));

            std::string ops;
            ops += "q /GS0 gs\n";
            if (hasFill || hasBorder) {
                float bw = hasBorder ? std::max(0.5f, borderWidth) : 0.f;
                float inset = bw * 0.5f;
                if (hasFill) {
                    appendFloat(ops, fillColor[0]); ops += " ";
                    appendFloat(ops, fillColor[1]); ops += " ";
                    appendFloat(ops, fillColor[2]); ops += " rg ";
                }
                if (hasBorder) {
                    appendFloat(ops, bw); ops += " w ";
                    appendFloat(ops, borderColor[0]); ops += " ";
                    appendFloat(ops, borderColor[1]); ops += " ";
                    appendFloat(ops, borderColor[2]); ops += " RG ";
                }
                fz_point c0 = pageToPdf(page, {pageBox.x0 + inset, pageBox.y0 + inset});
                fz_point c1 = pageToPdf(page, {pageBox.x1 - inset, pageBox.y0 + inset});
                fz_point c2 = pageToPdf(page, {pageBox.x1 - inset, pageBox.y1 - inset});
                fz_point c3 = pageToPdf(page, {pageBox.x0 + inset, pageBox.y1 - inset});
                appendFloat(ops, c0.x); ops += " "; appendFloat(ops, c0.y); ops += " m ";
                appendFloat(ops, c1.x); ops += " "; appendFloat(ops, c1.y); ops += " l ";
                appendFloat(ops, c2.x); ops += " "; appendFloat(ops, c2.y); ops += " l ";
                appendFloat(ops, c3.x); ops += " "; appendFloat(ops, c3.y); ops += " l h ";
                if (hasFill && hasBorder) ops += "B\n";
                else if (hasFill) ops += "f\n";
                else ops += "S\n";
            }

            ops += "BT ";
            appendFloat(ops, textColor[0]); ops += " ";
            appendFloat(ops, textColor[1]); ops += " ";
            appendFloat(ops, textColor[2]); ops += " rg /F0 ";
            appendFloat(ops, sz); ops += " Tf\n";
            // Linear part maps page-display (+X right, -Y up) into PDF user space for any /Rotate angle.
            float ta = invCtm.a, tb = invCtm.b, tc = -invCtm.c, td = -invCtm.d;
            float curPageY = pageBox.y0 + pad + sz * 0.92f;
            for (const auto &ld : lineData) {
                float pageTx = pageBox.x0 + pad;
                if (quadding == 2) {
                    pageTx = std::max(pageBox.x0 + pad, pageBox.x1 - pad - ld.widthPt);
                } else if (quadding == 1) {
                    pageTx = std::max(pageBox.x0 + pad, pageBox.x0 + (boxW - ld.widthPt) * 0.5f);
                }
                fz_point pdfPos = pageToPdf(page, {pageTx, curPageY});
                appendFloat(ops, ta); ops += " ";
                appendFloat(ops, tb); ops += " ";
                appendFloat(ops, tc); ops += " ";
                appendFloat(ops, td); ops += " ";
                appendFloat(ops, pdfPos.x); ops += " ";
                appendFloat(ops, pdfPos.y); ops += " Tm <";
                for (uint16_t gid : ld.gids) {
                    char hx[8];
                    snprintf(hx, sizeof(hx), "%04X", gid);
                    ops += hx;
                }
                ops += "> Tj\n";
                curPageY += lineH;
            }
            ops += "ET Q\n";
            setApStream(ctx, doc, annot, pdfBox, ops, std::clamp(alpha, 0.05f, 1.f), nullptr, fontRef);
            pdf_drop_obj(ctx, fontRef);
            return;
        }
    } else {
        if (face) FT_Done_Face(face);
        if (ft) FT_Done_FreeType(ft);
    }

    fz_rect box = pdfRectIn;
    if (box.x1 < box.x0) std::swap(box.x0, box.x1);
    if (box.y1 < box.y0) std::swap(box.y0, box.y1);
    fz_point pos = pageToPdf(page, {box.x0, box.y0});
    float c[3] = {textColor[0], textColor[1], textColor[2]};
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
    } else if (type == ANNOT_TYPE_LINE && lineHasArrowEnding(ctx, a->obj)) {
        type = ANNOT_TYPE_ARROW;
    }

    fz_rect bounds = fz_empty_rect;
    fz_bound_page(ctx, reinterpret_cast<fz_page *>(page), &bounds);

    int objNum = a->obj ? pdf_to_num(ctx, a->obj) : -1;
    fz_rect logicalPageRect = a->pagerect;
    if (type == ANNOT_TYPE_SQUARE || type == ANNOT_TYPE_CIRCLE) {
        fz_rect logicalPdfRect = insetShapeRectByRD(ctx, a->obj, a->rect);
        logicalPageRect = logicalPdfRect;
        fz_transform_rect(&logicalPageRect, &page->ctm);
    }
    fz_point p0 = pageToNorm(bounds, {logicalPageRect.x0, logicalPageRect.y0});
    fz_point p1 = pageToNorm(bounds, {logicalPageRect.x1, logicalPageRect.y1});
    float rL = std::min(p0.x, p1.x);
    float rT = std::min(p0.y, p1.y);
    float rR = std::max(p0.x, p1.x);
    float rB = std::max(p0.y, p1.y);

    float color[3] = {1.f, 0.85f, 0.2f};
    if (!readRgbArray(ctx, pdf_dict_get(ctx, a->obj, PDF_NAME_C), color)) {
        color[0] = 1.f; color[1] = 0.85f; color[2] = 0.2f;
    }

    float opacity = 1.f;
    pdf_obj *caObj = pdf_dict_get(ctx, a->obj, PDF_NAME_CA);
    if (caObj) opacity = std::clamp(pdf_to_real(ctx, caObj), 0.05f, 1.f);
    if (type == ANNOT_TYPE_HIGHLIGHT || type == ANNOT_TYPE_INK_HIGHLIGHT) opacity = 1.f;

    float borderWidth = readBorderWidth(ctx, a->obj, 2.f);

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
        // For FreeText, extract text color from /DA when present
        if (type == ANNOT_TYPE_FREETEXT) {
            size_t rgPos = da.find(" rg");
            if (rgPos != std::string::npos) {
                float rr = 0.f, gg = 0.f, bb = 0.f;
                if (sscanf(da.c_str(), "%f %f %f rg", &rr, &gg, &bb) == 3) {
                    color[0] = std::clamp(rr, 0.f, 1.f);
                    color[1] = std::clamp(gg, 0.f, 1.f);
                    color[2] = std::clamp(bb, 0.f, 1.f);
                }
            }
        }
    }

    std::string contents = readPdfUtf8String(ctx, doc, pdf_dict_get(ctx, a->obj, PDF_NAME_Contents));
    std::string author = readPdfUtf8String(ctx, doc, pdf_dict_gets(ctx, a->obj, "T"));
    std::string modDate = readPdfUtf8String(ctx, doc, pdf_dict_gets(ctx, a->obj, "M"));

    std::vector<float> quadNorm;
    pdf_obj *qpObj = pdf_dict_get(ctx, a->obj, PDF_NAME_QuadPoints);
    if (qpObj && pdf_is_array(ctx, qpObj)) {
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

    std::vector<float> inkFlat;
    pdf_obj *inkObj = pdf_dict_get(ctx, a->obj, PDF_NAME_InkList);
    if (inkObj && pdf_is_array(ctx, inkObj)) {
        int sCount = pdf_array_len(ctx, inkObj);
        inkFlat.push_back(static_cast<float>(sCount));
        for (int s = 0; s < sCount; ++s) {
            pdf_obj *arc = pdf_array_get(ctx, inkObj, s);
            if (!arc || !pdf_is_array(ctx, arc)) {
                inkFlat.push_back(0.f);
                continue;
            }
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

    float fillColor[3] = {1.f, 1.f, 1.f};
    bool hasFill = false;
    if (type == ANNOT_TYPE_FREETEXT) {
        hasFill = readRgbArray(ctx, pdf_dict_get(ctx, a->obj, PDF_NAME_C), fillColor) ||
                  readRgbArray(ctx, pdf_dict_gets(ctx, a->obj, "IC"), fillColor);
    } else {
        hasFill = readRgbArray(ctx, pdf_dict_gets(ctx, a->obj, "IC"), fillColor);
    }

    float borderColor[3] = {0.f, 0.f, 0.f};
    bool hasBorderColor = (type == ANNOT_TYPE_FREETEXT) && readFreeTextBorderColor(ctx, a->obj, borderColor);

    int alignment = 2;
    pdf_obj *qObj = pdf_dict_gets(ctx, a->obj, "Q");
    if (qObj) alignment = std::clamp(pdf_to_int(ctx, qObj), 0, 2);

    float linePts[4] = {0.f, 0.f, 0.f, 0.f};
    bool hasLinePts = false;
    if (type == ANNOT_TYPE_LINE || type == ANNOT_TYPE_ARROW) {
        pdf_obj *lObj = pdf_dict_gets(ctx, a->obj, "L");
        if (lObj && pdf_is_array(ctx, lObj) && pdf_array_len(ctx, lObj) >= 4) {
            fz_point s0 = pageToNorm(bounds, pdfToPage(page, {pdf_to_real(ctx, pdf_array_get(ctx, lObj, 0)), pdf_to_real(ctx, pdf_array_get(ctx, lObj, 1))}));
            fz_point s1 = pageToNorm(bounds, pdfToPage(page, {pdf_to_real(ctx, pdf_array_get(ctx, lObj, 2)), pdf_to_real(ctx, pdf_array_get(ctx, lObj, 3))}));
            linePts[0] = s0.x; linePts[1] = s0.y;
            linePts[2] = s1.x; linePts[3] = s1.y;
            hasLinePts = true;
        }
    }

    int inReplyTo = -1;
    pdf_obj *irtObj = pdf_dict_gets(ctx, a->obj, "IRT");
    if (irtObj) {
        int num = pdf_to_num(ctx, irtObj);
        if (num > 0) inReplyTo = num;
    }
    std::string replyType;
    pdf_obj *rtObj = pdf_dict_gets(ctx, a->obj, "RT");
    if (rtObj && pdf_is_name(ctx, rtObj)) {
        const char *rtName = pdf_to_name(ctx, rtObj);
        if (rtName) replyType = rtName;
    }

    std::vector<float> eraseMaskFlat;
    if (type == ANNOT_TYPE_SQUARE || type == ANNOT_TYPE_CIRCLE) {
        eraseMaskFlat = readEraseMaskFlat(ctx, a->obj);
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
    if (!quadNorm.empty()) response.addFloatArray(static_cast<int>(quadNorm.size()), quadNorm.data(), true);
    response.addInt(static_cast<uint32_t>(inkFlat.size()));
    if (!inkFlat.empty()) response.addFloatArray(static_cast<int>(inkFlat.size()), inkFlat.data(), true);
    // Extended properties
    response.addInt(hasFill ? 1u : 0u);
    if (hasFill) response.addFloatArray(3, fillColor, true);
    response.addInt(hasBorderColor ? 1u : 0u);
    if (hasBorderColor) response.addFloatArray(3, borderColor, true);
    response.addInt(static_cast<uint32_t>(alignment));
    response.addInt(hasLinePts ? 1u : 0u);
    if (hasLinePts) response.addFloatArray(4, linePts, true);
    response.addInt(static_cast<uint32_t>(inReplyTo));
    response.addIpcString(replyType.c_str(), true);
    response.addInt(static_cast<uint32_t>(eraseMaskFlat.size()));
    if (!eraseMaskFlat.empty()) response.addFloatArray(static_cast<int>(eraseMaskFlat.size()), eraseMaskFlat.data(), true);
}

void writeInkListFromFlat(
    fz_context *ctx,
    pdf_document *doc,
    pdf_page *page,
    pdf_annot *annot,
    const fz_rect &bounds,
    const float *inkArr,
    uint32_t inkFloatCount,
    const float color[3],
    float borderWidth,
    std::vector<std::vector<fz_point>> &outPdfPaths
) {
    std::vector<fz_point> flatPagePts;
    std::vector<int> counts;
    outPdfPaths.clear();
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
                outPdfPaths.push_back(std::move(strokePdf));
            }
        }
    }
    if (!counts.empty()) {
        pdf_set_ink_annot_list(ctx, doc, annot, flatPagePts.data(), counts.data(), static_cast<int>(counts.size()), const_cast<float *>(color), std::max(0.5f, borderWidth));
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

void MuPdfBridge::processRenderClean(CmdRequest &request, CmdResponse &response) {
    response.cmd = CMD_RES_PDF_RENDER_CLEAN;
    if (!document || !pages) {
        response.result = RES_ILLEGAL_STATE;
        return;
    }
    pdf_document *pdf = pdf_specifics(ctx, document);
    if (!pdf) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }
    uint32_t pageIdx = 0, hiddenObjNum = 0, w = 0, h = 0;
    float *matrix = nullptr;
    CmdDataIterator iter(request.first);
    iter.getInt(&pageIdx)
        .getInt(&hiddenObjNum)
        .getInt(&w)
        .getInt(&h)
        .getFloatArray(&matrix, RENDER_MATRIX_SIZE);
    if (!iter.isValid() || pageIdx >= pageCount || w == 0 || h == 0 || w > 4096 || h > 4096) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    fz_matrix ctm = fz_identity;
    ctm.a = matrix[0]; ctm.b = matrix[1]; ctm.c = matrix[2];
    ctm.d = matrix[3]; ctm.e = matrix[4]; ctm.f = matrix[5];

    ctx->erapdf_slowcmyk = HARDCONFIG_MUPDF_SLOW_CMYK;
    ctx->flag_interpolate_images = 1;
    ctx->erapdf_nightmode = config_invert_images;
    eraConfig.applyToCtx(ctx);

    pdf_annot *target = nullptr;
    pdf_obj *oldFlagsObj = nullptr;
    bool hadFlags = false;
    bool modifiedFlag = false;

    fz_try(ctx) {
        pdf_page *page = reinterpret_cast<pdf_page *>(getPage(pageIdx, false));
        if (page) {
            target = findAnnotByObjNum(ctx, page, static_cast<int>(hiddenObjNum));
            if (target && target->obj) {
                pdf_obj *existing = pdf_dict_gets(ctx, target->obj, "F");
                int curFlags = existing ? pdf_to_int(ctx, existing) : 0;
                hadFlags = (existing != nullptr);
                if (existing) oldFlagsObj = pdf_keep_obj(ctx, existing);
                pdf_dict_puts_drop(ctx, target->obj, "F", pdf_new_int(ctx, pdf, curFlags | F_Hidden));
                modifiedFlag = true;
                invalidatePageCache(pageIdx);
            }
        }
    } fz_catch(ctx) {
        modifiedFlag = false;
    }

    auto pixelsHolder = new CmdData();
    int size = static_cast<int>(w) * static_cast<int>(h) * 4;
    auto pixels = pixelsHolder->newByteArray(size);
    bool ok = renderPage(pageIdx, static_cast<int>(w), static_cast<int>(h), pixels, &ctm);

    if (modifiedFlag) {
        fz_try(ctx) {
            pdf_page *page = reinterpret_cast<pdf_page *>(getPage(pageIdx, false));
            pdf_annot *restore = page ? findAnnotByObjNum(ctx, page, static_cast<int>(hiddenObjNum)) : nullptr;
            if (restore && restore->obj) {
                if (hadFlags && oldFlagsObj) {
                    pdf_dict_puts_drop(ctx, restore->obj, "F", pdf_keep_obj(ctx, oldFlagsObj));
                } else {
                    pdf_dict_dels(ctx, restore->obj, "F");
                }
            }
            invalidatePageCache(pageIdx);
        } fz_catch(ctx) {}
    }
    if (oldFlagsObj) pdf_drop_obj(ctx, oldFlagsObj);

    if (ok) {
        response.addData(pixelsHolder);
    } else {
        response.result = RES_INTERNAL_ERROR;
        delete pixelsHolder;
    }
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

    uint32_t pageIdx = 0, type = 0, quadFloatCount = 0, inkFloatCount = 0, eraseMaskFloatCount = 0;
    uint32_t hasFill = 0, hasBorderColor = 0, alignment = 2, hasLinePts = 0, rawIrt = 0xFFFFFFFFu;
    float *rectArr = nullptr, *colorArr = nullptr, *fillArr = nullptr, *borderColArr = nullptr, *lineArr = nullptr, *eraseMaskArr = nullptr;
    float opacity = 1.f, borderWidth = 2.f, fontSize = 14.f;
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
    if (quadFloatCount > 0) iter.getFloatArray(&quadArr, static_cast<int>(quadFloatCount));
    iter.getInt(&inkFloatCount);
    float *inkArr = nullptr;
    if (inkFloatCount > 0) iter.getFloatArray(&inkArr, static_cast<int>(inkFloatCount));
    iter.getInt(&hasFill);
    if (hasFill) iter.getFloatArray(&fillArr, 3);
    iter.getInt(&hasBorderColor);
    if (hasBorderColor) iter.getFloatArray(&borderColArr, 3);
    iter.getInt(&alignment);
    iter.getInt(&hasLinePts);
    if (hasLinePts) iter.getFloatArray(&lineArr, 4);
    iter.getInt(&rawIrt);
    iter.getInt(&eraseMaskFloatCount);
    if (eraseMaskFloatCount > 0) iter.getFloatArray(&eraseMaskArr, static_cast<int>(eraseMaskFloatCount));

    fz_annot_type fzType = FZ_ANNOT_TEXT;
    if (!iter.isValid() || pageIdx >= pageCount || !toFzAnnotType(static_cast<int>(type), &fzType)) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }
    if ((type == ANNOT_TYPE_INK || type == ANNOT_TYPE_INK_HIGHLIGHT) && (inkFloatCount < 4 || !inkArr)) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    std::string contents = contentsPtr ? reinterpret_cast<const char *>(contentsPtr) : "";
    std::string author = authorPtr ? reinterpret_cast<const char *>(authorPtr) : "Asfara";
    float color[3] = {colorArr[0], colorArr[1], colorArr[2]};
    float fillColor[3] = {hasFill && fillArr ? fillArr[0] : 1.f, hasFill && fillArr ? fillArr[1] : 1.f, hasFill && fillArr ? fillArr[2] : 1.f};
    float borderColor[3] = {hasBorderColor && borderColArr ? borderColArr[0] : 0.f, hasBorderColor && borderColArr ? borderColArr[1] : 0.f, hasBorderColor && borderColArr ? borderColArr[2] : 0.f};
    int inReplyTo = (rawIrt == 0xFFFFFFFFu) ? -1 : static_cast<int>(rawIrt);

    fz_try(ctx) {
        pdf_page *page = reinterpret_cast<pdf_page *>(getPage(pageIdx, false));
        if (!page) fz_throw(ctx, FZ_ERROR_GENERIC, "page not found");
        fz_rect bounds = fz_empty_rect;
        fz_bound_page(ctx, reinterpret_cast<fz_page *>(page), &bounds);

        pdf_annot *annot = pdf_create_annot(ctx, pdf, page, fzType);
        if (!annot) fz_throw(ctx, FZ_ERROR_GENERIC, "pdf_create_annot failed");

        float effectiveOpacity = (type == ANNOT_TYPE_HIGHLIGHT || type == ANNOT_TYPE_INK_HIGHLIGHT)
            ? 1.f
            : std::clamp(opacity, 0.05f, 1.f);
        pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_CA, pdf_new_real(ctx, pdf, effectiveOpacity));
        putPdfUtf8String(ctx, pdf, annot->obj, "T", author);
        std::string date = nowPdfDate();
        pdf_dict_puts_drop(ctx, annot->obj, "M", pdf_new_string(ctx, pdf, date.c_str(), static_cast<int>(date.size())));
        if (!contents.empty()) putPdfUtf8String(ctx, pdf, annot->obj, "Contents", contents);

        if (inReplyTo > 0) {
            pdf_annot *parent = findAnnotByObjNum(ctx, page, inReplyTo);
            if (parent && parent->obj) {
                pdf_dict_puts_drop(ctx, annot->obj, "IRT", pdf_keep_obj(ctx, parent->obj));
                pdf_dict_puts_drop(ctx, annot->obj, "RT", pdf_new_name(ctx, pdf, "Reply"));
                // Replies are hidden from visual clutter on the PDF page itself.
                pdf_dict_puts_drop(ctx, annot->obj, "F", pdf_new_int(ctx, pdf, F_Hidden | F_NoView));
            }
        }

        if (type == ANNOT_TYPE_FREETEXT) {
            if (hasFill) setRgbArray(ctx, pdf, annot->obj, "C", fillColor);
            else pdf_dict_del(ctx, annot->obj, PDF_NAME_C);
            setFreeTextBorderColor(ctx, pdf, annot->obj, hasBorderColor != 0, borderColor);
            setBorderWidth(ctx, pdf, annot->obj, hasBorderColor ? std::max(0.5f, borderWidth) : 0.f);
            fz_point pt0 = pageToPdf(page, normToPage(bounds, rectArr[0], rectArr[1]));
            fz_point pt1 = pageToPdf(page, normToPage(bounds, rectArr[2], rectArr[3]));
            fz_rect pdfRect = {
                std::min(pt0.x, pt1.x), std::min(pt0.y, pt1.y),
                std::max(pt0.x, pt1.x), std::max(pt0.y, pt1.y)
            };
            buildFreeTextAppearance(
                ctx, pdf, page, annot, pdfRect, contents, annotationFontPath, fontSize,
                color, hasFill != 0, fillColor, hasBorderColor != 0, borderColor,
                borderWidth, static_cast<int>(alignment), effectiveOpacity
            );
        } else if (type == ANNOT_TYPE_HIGHLIGHT || type == ANNOT_TYPE_UNDERLINE ||
                   type == ANNOT_TYPE_STRIKEOUT || type == ANNOT_TYPE_SQUIGGLY) {
            setRgbArray(ctx, pdf, annot->obj, "C", color);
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
            buildMarkupAppearance(ctx, pdf, page, annot, static_cast<int>(type), pdfQuadPts, color, effectiveOpacity);
        } else if (type == ANNOT_TYPE_TEXT) {
            setRgbArray(ctx, pdf, annot->obj, "C", color);
            fz_point pt = normToPage(bounds, rectArr[0], rectArr[1]);
            pdf_set_text_annot_position(ctx, pdf, annot, pt);
            pdf_dict_puts_drop(ctx, annot->obj, "Name", pdf_new_name(ctx, pdf, "Note"));
            if (inReplyTo <= 0) {
                buildStickyNoteAppearance(ctx, pdf, annot, color, effectiveOpacity);
            }
        } else if (type == ANNOT_TYPE_INK || type == ANNOT_TYPE_INK_HIGHLIGHT) {
            bool isInkHighlight = (type == ANNOT_TYPE_INK_HIGHLIGHT);
            setRgbArray(ctx, pdf, annot->obj, "C", color);
            setBorderWidth(ctx, pdf, annot->obj, std::max(0.5f, borderWidth));
            std::vector<std::vector<fz_point>> pdfPaths;
            writeInkListFromFlat(ctx, pdf, page, annot, bounds, inkArr, inkFloatCount, color, borderWidth, pdfPaths);
            if (!pdfPaths.empty()) {
                buildInkAppearance(ctx, pdf, page, annot, pdfPaths, color, isInkHighlight ? 1.f : effectiveOpacity, std::max(0.5f, borderWidth), isInkHighlight);
            }
        } else if (type == ANNOT_TYPE_SQUARE || type == ANNOT_TYPE_CIRCLE) {
            setRgbArray(ctx, pdf, annot->obj, "C", color);
            if (hasFill) setRgbArray(ctx, pdf, annot->obj, "IC", fillColor);
            setBorderWidth(ctx, pdf, annot->obj, std::max(0.5f, borderWidth));
            if (eraseMaskFloatCount > 0 && eraseMaskArr) {
                writeEraseMaskFlat(ctx, pdf, annot->obj, eraseMaskArr, eraseMaskFloatCount);
            }
            fz_point pt0 = pageToPdf(page, normToPage(bounds, rectArr[0], rectArr[1]));
            fz_point pt1 = pageToPdf(page, normToPage(bounds, rectArr[2], rectArr[3]));
            fz_rect pdfRect = {
                std::min(pt0.x, pt1.x), std::min(pt0.y, pt1.y),
                std::max(pt0.x, pt1.x), std::max(pt0.y, pt1.y)
            };
            buildShapeAppearance(ctx, pdf, page, annot, static_cast<int>(type), pdfRect, color, hasFill != 0, fillColor, effectiveOpacity, borderWidth);
        } else if (type == ANNOT_TYPE_LINE || type == ANNOT_TYPE_ARROW) {
            bool isArrow = (type == ANNOT_TYPE_ARROW);
            setRgbArray(ctx, pdf, annot->obj, "C", color);
            setBorderWidth(ctx, pdf, annot->obj, std::max(0.5f, borderWidth));
            fz_point p0 = hasLinePts && lineArr
                ? pageToPdf(page, normToPage(bounds, lineArr[0], lineArr[1]))
                : pageToPdf(page, normToPage(bounds, rectArr[0], rectArr[1]));
            fz_point p1 = hasLinePts && lineArr
                ? pageToPdf(page, normToPage(bounds, lineArr[2], lineArr[3]))
                : pageToPdf(page, normToPage(bounds, rectArr[2], rectArr[3]));
            setLineEndpointsPdf(ctx, pdf, annot->obj, p0, p1, isArrow);
            buildLineAppearance(ctx, pdf, page, annot, p0, p1, isArrow, color, effectiveOpacity, borderWidth);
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

    uint32_t pageIdx = 0, objNum = 0, hasFill = 0, hasBorderColor = 0, alignment = 2, hasRect = 0, hasLinePts = 0, inkFloatCount = 0, quadFloatCount = 0;
    uint32_t eraseMaskMode = 0xFFFFFFFFu; // -1 = keep existing, 0 = clear, >0 = replace
    float *colorArr = nullptr, *fillArr = nullptr, *borderColArr = nullptr, *rectArr = nullptr, *lineArr = nullptr, *inkArr = nullptr, *quadArr = nullptr, *eraseMaskArr = nullptr;
    float opacity = 1.f, borderWidth = 2.f, fontSize = 14.f;
    uint8_t *contentsPtr = nullptr;

    CmdDataIterator iter(request.first);
    iter.getInt(&pageIdx)
        .getInt(&objNum)
        .getFloatArray(&colorArr, 3)
        .getFloat(&opacity)
        .getFloat(&borderWidth)
        .getFloat(&fontSize)
        .optionalByteArray(&contentsPtr, nullptr)
        .getInt(&hasFill);
    if (hasFill) iter.getFloatArray(&fillArr, 3);
    iter.getInt(&hasBorderColor);
    if (hasBorderColor) iter.getFloatArray(&borderColArr, 3);
    iter.getInt(&alignment);
    iter.getInt(&hasRect);
    if (hasRect) iter.getFloatArray(&rectArr, 4);
    iter.getInt(&hasLinePts);
    if (hasLinePts) iter.getFloatArray(&lineArr, 4);
    iter.getInt(&inkFloatCount);
    if (inkFloatCount > 0) iter.getFloatArray(&inkArr, static_cast<int>(inkFloatCount));
    iter.getInt(&quadFloatCount);
    if (quadFloatCount > 0) iter.getFloatArray(&quadArr, static_cast<int>(quadFloatCount));
    iter.getInt(&eraseMaskMode);
    if (eraseMaskMode != 0xFFFFFFFFu && eraseMaskMode > 0) {
        iter.getFloatArray(&eraseMaskArr, static_cast<int>(eraseMaskMode));
    }

    if (!iter.isValid() || pageIdx >= pageCount) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }

    std::string contents = contentsPtr ? reinterpret_cast<const char *>(contentsPtr) : "";
    float color[3] = {colorArr[0], colorArr[1], colorArr[2]};
    float fillColor[3] = {hasFill && fillArr ? fillArr[0] : 1.f, hasFill && fillArr ? fillArr[1] : 1.f, hasFill && fillArr ? fillArr[2] : 1.f};
    float borderColor[3] = {hasBorderColor && borderColArr ? borderColArr[0] : 0.f, hasBorderColor && borderColArr ? borderColArr[1] : 0.f, hasBorderColor && borderColArr ? borderColArr[2] : 0.f};

    fz_try(ctx) {
        pdf_page *page = reinterpret_cast<pdf_page *>(getPage(pageIdx, false));
        if (!page) fz_throw(ctx, FZ_ERROR_GENERIC, "page not found");
        pdf_annot *annot = findAnnotByObjNum(ctx, page, static_cast<int>(objNum));
        if (!annot) fz_throw(ctx, FZ_ERROR_GENERIC, "annot not found");

        fz_rect bounds = fz_empty_rect;
        fz_bound_page(ctx, reinterpret_cast<fz_page *>(page), &bounds);

        pdf_xref_ensure_incremental_object(ctx, pdf, static_cast<int>(objNum));
        int type = fromFzAnnotType(pdf_annot_type(ctx, annot));
        bool isInkHighlight = (type == ANNOT_TYPE_INK) && annotIsHighlighterBlend(ctx, annot);
        bool isArrow = (type == ANNOT_TYPE_LINE) && lineHasArrowEnding(ctx, annot->obj);

        float effectiveOpacity = (isInkHighlight || type == ANNOT_TYPE_HIGHLIGHT)
            ? 1.f
            : std::clamp(opacity, 0.05f, 1.f);
        pdf_dict_put_drop(ctx, annot->obj, PDF_NAME_CA, pdf_new_real(ctx, pdf, effectiveOpacity));
        putPdfUtf8String(ctx, pdf, annot->obj, "Contents", contents);
        std::string date = nowPdfDate();
        pdf_dict_puts_drop(ctx, annot->obj, "M", pdf_new_string(ctx, pdf, date.c_str(), static_cast<int>(date.size())));

        fz_rect targetPdfRect = annot->rect;
        if (hasRect && rectArr) {
            fz_point pt0 = pageToPdf(page, normToPage(bounds, rectArr[0], rectArr[1]));
            fz_point pt1 = pageToPdf(page, normToPage(bounds, rectArr[2], rectArr[3]));
            targetPdfRect = {
                std::min(pt0.x, pt1.x), std::min(pt0.y, pt1.y),
                std::max(pt0.x, pt1.x), std::max(pt0.y, pt1.y)
            };
        } else if (type == ANNOT_TYPE_SQUARE || type == ANNOT_TYPE_CIRCLE) {
            targetPdfRect = insetShapeRectByRD(ctx, annot->obj, annot->rect);
        }

        if (type == ANNOT_TYPE_HIGHLIGHT || type == ANNOT_TYPE_UNDERLINE ||
            type == ANNOT_TYPE_STRIKEOUT || type == ANNOT_TYPE_SQUIGGLY) {
            setRgbArray(ctx, pdf, annot->obj, "C", color);
            std::vector<fz_point> pdfQuads;
            if (quadFloatCount >= 4 && quadArr) {
                std::vector<fz_point> pageQuadPts;
                for (uint32_t i = 0; i + 3 < quadFloatCount; i += 4) {
                    float l = quadArr[i], t = quadArr[i + 1], r = quadArr[i + 2], b = quadArr[i + 3];
                    fz_point tl = normToPage(bounds, l, t);
                    fz_point tr = normToPage(bounds, r, t);
                    fz_point bl = normToPage(bounds, l, b);
                    fz_point br = normToPage(bounds, r, b);
                    pageQuadPts.push_back(tl); pageQuadPts.push_back(tr);
                    pageQuadPts.push_back(bl); pageQuadPts.push_back(br);
                    pdfQuads.push_back(pageToPdf(page, tl));
                    pdfQuads.push_back(pageToPdf(page, tr));
                    pdfQuads.push_back(pageToPdf(page, bl));
                    pdfQuads.push_back(pageToPdf(page, br));
                }
                pdf_set_markup_annot_quadpoints(ctx, pdf, annot, pageQuadPts.data(), static_cast<int>(pageQuadPts.size()));
            } else {
                pdf_obj *qpObj = pdf_dict_get(ctx, annot->obj, PDF_NAME_QuadPoints);
                if (qpObj && pdf_is_array(ctx, qpObj)) {
                    int len = pdf_array_len(ctx, qpObj);
                    for (int i = 0; i + 1 < len; i += 2) {
                        pdfQuads.push_back({
                            pdf_to_real(ctx, pdf_array_get(ctx, qpObj, i)),
                            pdf_to_real(ctx, pdf_array_get(ctx, qpObj, i + 1))
                        });
                    }
                }
            }
            buildMarkupAppearance(ctx, pdf, page, annot, type, pdfQuads, color, effectiveOpacity);
        } else if (type == ANNOT_TYPE_TEXT) {
            setRgbArray(ctx, pdf, annot->obj, "C", color);
            if (hasRect && rectArr) {
                fz_point pt = normToPage(bounds, rectArr[0], rectArr[1]);
                pdf_set_text_annot_position(ctx, pdf, annot, pt);
            }
            bool isReply = (pdf_dict_gets(ctx, annot->obj, "IRT") != nullptr);
            if (!isReply) {
                buildStickyNoteAppearance(ctx, pdf, annot, color, effectiveOpacity);
            }
        } else if (type == ANNOT_TYPE_FREETEXT) {
            if (hasFill) setRgbArray(ctx, pdf, annot->obj, "C", fillColor);
            else pdf_dict_del(ctx, annot->obj, PDF_NAME_C);
            setFreeTextBorderColor(ctx, pdf, annot->obj, hasBorderColor != 0, borderColor);
            setBorderWidth(ctx, pdf, annot->obj, hasBorderColor ? std::max(0.5f, borderWidth) : 0.f);
            buildFreeTextAppearance(
                ctx, pdf, page, annot, targetPdfRect, contents, annotationFontPath, fontSize,
                color, hasFill != 0, fillColor, hasBorderColor != 0, borderColor,
                borderWidth, static_cast<int>(alignment), effectiveOpacity
            );
        } else if (type == ANNOT_TYPE_INK) {
            setRgbArray(ctx, pdf, annot->obj, "C", color);
            float bw = std::max(0.5f, borderWidth);
            setBorderWidth(ctx, pdf, annot->obj, bw);
            std::vector<std::vector<fz_point>> pdfPaths;
            if (inkFloatCount > 0 && inkArr) {
                writeInkListFromFlat(ctx, pdf, page, annot, bounds, inkArr, inkFloatCount, color, bw, pdfPaths);
            } else {
                pdf_obj *inkObj = pdf_dict_get(ctx, annot->obj, PDF_NAME_InkList);
                if (inkObj && pdf_is_array(ctx, inkObj)) {
                    int sCount = pdf_array_len(ctx, inkObj);
                    for (int s = 0; s < sCount; ++s) {
                        pdf_obj *arc = pdf_array_get(ctx, inkObj, s);
                        if (!arc || !pdf_is_array(ctx, arc)) continue;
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
            }
            if (!pdfPaths.empty()) {
                buildInkAppearance(ctx, pdf, page, annot, pdfPaths, color, isInkHighlight ? 1.f : effectiveOpacity, bw, isInkHighlight);
            }
        } else if (type == ANNOT_TYPE_SQUARE || type == ANNOT_TYPE_CIRCLE) {
            setRgbArray(ctx, pdf, annot->obj, "C", color);
            if (hasFill) setRgbArray(ctx, pdf, annot->obj, "IC", fillColor);
            else pdf_dict_dels(ctx, annot->obj, "IC");
            setBorderWidth(ctx, pdf, annot->obj, std::max(0.5f, borderWidth));
            if (eraseMaskMode == 0) {
                writeEraseMaskFlat(ctx, pdf, annot->obj, nullptr, 0);
            } else if (eraseMaskMode != 0xFFFFFFFFu && eraseMaskMode > 0 && eraseMaskArr) {
                writeEraseMaskFlat(ctx, pdf, annot->obj, eraseMaskArr, eraseMaskMode);
            }
            buildShapeAppearance(ctx, pdf, page, annot, type, targetPdfRect, color, hasFill != 0, fillColor, effectiveOpacity, borderWidth);
        } else if (type == ANNOT_TYPE_LINE) {
            setRgbArray(ctx, pdf, annot->obj, "C", color);
            setBorderWidth(ctx, pdf, annot->obj, std::max(0.5f, borderWidth));
            fz_point p0, p1;
            if (hasLinePts && lineArr) {
                p0 = pageToPdf(page, normToPage(bounds, lineArr[0], lineArr[1]));
                p1 = pageToPdf(page, normToPage(bounds, lineArr[2], lineArr[3]));
            } else {
                pdf_obj *lObj = pdf_dict_gets(ctx, annot->obj, "L");
                if (lObj && pdf_is_array(ctx, lObj) && pdf_array_len(ctx, lObj) >= 4) {
                    p0 = {pdf_to_real(ctx, pdf_array_get(ctx, lObj, 0)), pdf_to_real(ctx, pdf_array_get(ctx, lObj, 1))};
                    p1 = {pdf_to_real(ctx, pdf_array_get(ctx, lObj, 2)), pdf_to_real(ctx, pdf_array_get(ctx, lObj, 3))};
                } else {
                    p0 = {targetPdfRect.x0, targetPdfRect.y0};
                    p1 = {targetPdfRect.x1, targetPdfRect.y1};
                }
            }
            setLineEndpointsPdf(ctx, pdf, annot->obj, p0, p1, isArrow);
            buildLineAppearance(ctx, pdf, page, annot, p0, p1, isArrow, color, effectiveOpacity, borderWidth);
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

        // Delete any child /IRT reply annotations first so no orphan replies remain.
        std::vector<int> childReplies;
        for (pdf_annot *a = pdf_first_annot(ctx, page); a != nullptr; a = pdf_next_annot(ctx, page, a)) {
            if (!a->obj) continue;
            pdf_obj *irt = pdf_dict_gets(ctx, a->obj, "IRT");
            if (irt && pdf_to_num(ctx, irt) == static_cast<int>(objNum)) {
                childReplies.push_back(pdf_to_num(ctx, a->obj));
            }
        }
        for (int replyNum : childReplies) {
            pdf_annot *reply = findAnnotByObjNum(ctx, page, replyNum);
            if (reply) pdf_delete_annot(ctx, pdf, page, reply);
        }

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
    uint32_t clearDirty = 1;
    CmdDataIterator iter(request.first);
    if (!iter.getByteArray(&outPathPtr).getInt(&preferIncremental).isValid() || !outPathPtr) {
        response.result = RES_BAD_REQ_DATA;
        return;
    }
    // Optional trailing clearDirty flag (0 when saving a separate copy).
    uint32_t parsedClearDirty = 1;
    if (iter.getInt(&parsedClearDirty).isValid()) {
        clearDirty = parsedClearDirty;
    }

    std::string outPath = reinterpret_cast<const char *>(outPathPtr);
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

    if (clearDirty != 0) {
        pdf->dirty = 0;
    }
    response.addInt(savedIncrementally ? 1u : 0u);
}
