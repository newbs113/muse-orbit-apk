package com.musegalaxy.wrapper;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Wire protocols shared with Muse Galaxy (Windows logic.js) over the
 * sync server's message list, plus this app's attachment marker.
 *
 * Quest: text = "[QUEST] " + base64 fields joined by "|":
 *   id, slotId, judul, deskripsi (max 1500 chars), pemberi,
 *   prioritas (Rendah/Sedang/Tinggi), status
 *   (Antre/Dikerjakan/Review/Selesai), dibuat, diubah.
 * Latest diubah wins per quest id. Quest create/edit posts sender
 * "Quest", role "Mastermind", kind "brief".
 *
 * DM: text prefix "[[MG-DM:<slotId>]] ".
 * Room message from Joe: sender "Joe", text "[SAYA] " + isi, targeted
 * form "[SAYA] [KE:Alpha] isi".
 * Clean epoch: a message containing "[[MG-BERSIH]]" hides everything
 * older than it.
 * Attachment (new, ours): a line
 * "[[MG-FILE:<id>|<kategori>|<nama>]]" in the message text (one per
 * file; a message may carry several); the app strips every marker
 * and renders a file card per attachment instead. This is how an
 * agent (e.g. Alpha) sends a real file: upload the bytes to Data
 * Bank first, then post the DM with the marker + caption.
 */
final class Protocols {

    static final String QUEST_PREFIX = "[QUEST] ";
    static final String DM_PREFIX = "[[MG-DM:";
    static final String CLEAN_MARKER = "[[MG-BERSIH]]";
    static final String FILE_MARKER_PREFIX = "[[MG-FILE:";
    static final String[] PRIORITAS = {"Rendah", "Sedang", "Tinggi"};
    static final String[] STATUS = {"Antre", "Dikerjakan", "Review",
            "Selesai"};

    private Protocols() {
    }

    /** One server message. */
    static final class Msg {
        String id = "";
        String sender = "";
        String role = "";
        String kind = "";
        String text = "";
        String createdAt = "";
    }

    /** One decoded quest; messageIds = every server message carrying it. */
    static final class Quest {
        String id = "";
        String slotId = "";
        String judul = "";
        String deskripsi = "";
        String pemberi = "";
        String prioritas = "Sedang";
        String status = "Antre";
        String dibuat = "";
        String diubah = "";
        final List<String> messageIds = new ArrayList<>();
    }

    /** Parsed attachment marker. */
    static final class Attachment {
        String id = "";
        String kategori = "";
        String nama = "";
    }

    static List<Msg> parseMessages(JSONObject json) {
        List<Msg> result = new ArrayList<>();
        JSONArray array = json.optJSONArray("messages");
        if (array == null) {
            return result;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null) {
                result.add(parseMessage(item));
            }
        }
        return result;
    }

    /** One message object (also the POST /api/messages response). */
    static Msg parseMessage(JSONObject item) {
        Msg msg = new Msg();
        msg.id = stringField(item, "id");
        msg.sender = item.optString("sender", "");
        msg.role = item.optString("role", "");
        msg.kind = item.optString("kind", "");
        msg.text = item.optString("text", "");
        msg.createdAt = stringField(item, "createdAt");
        return msg;
    }

    /** id/createdAt may arrive as JSON numbers; keep their string form. */
    private static String stringField(JSONObject json, String key) {
        Object value = json.opt(key);
        return value == null || value == JSONObject.NULL
                ? "" : String.valueOf(value);
    }

    /**
     * Apply the clean epoch: everything at or before the last
     * [[MG-BERSIH]] marker is hidden.
     */
    static List<Msg> applyCleanEpoch(List<Msg> messages) {
        int cut = -1;
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i).text.contains(CLEAN_MARKER)) {
                cut = i;
            }
        }
        if (cut < 0) {
            return messages;
        }
        return new ArrayList<>(messages.subList(cut + 1, messages.size()));
    }

    static boolean isQuest(Msg msg) {
        return msg.text.startsWith(QUEST_PREFIX);
    }

    /** DM slotId from the "[[MG-DM:<slotId>]] " prefix, or null. */
    static String dmSlotId(String text) {
        if (!text.startsWith(DM_PREFIX)) {
            return null;
        }
        int end = text.indexOf("]]", DM_PREFIX.length());
        if (end < 0) {
            return null;
        }
        return text.substring(DM_PREFIX.length(), end).trim();
    }

    static boolean isDm(Msg msg) {
        return dmSlotId(msg.text) != null;
    }

    /** Message text without the DM marker prefix. */
    static String stripDmMarker(String text) {
        String slotId = dmSlotId(text);
        if (slotId == null) {
            return text;
        }
        int end = text.indexOf("]]", DM_PREFIX.length());
        String rest = text.substring(end + 2);
        return rest.startsWith(" ") ? rest.substring(1) : rest;
    }

    // ------------------------------------------------------------------
    // Quest encode/decode
    // ------------------------------------------------------------------

    static Quest decodeQuest(Msg msg) {
        if (!isQuest(msg)) {
            return null;
        }
        String payload = msg.text.substring(QUEST_PREFIX.length()).trim();
        String[] parts = payload.split("\\|", -1);
        if (parts.length < 9) {
            return null;
        }
        Quest quest = new Quest();
        quest.id = decodeField(parts[0]);
        quest.slotId = decodeField(parts[1]);
        quest.judul = decodeField(parts[2]);
        quest.deskripsi = decodeField(parts[3]);
        quest.pemberi = decodeField(parts[4]);
        quest.prioritas = decodeField(parts[5]);
        quest.status = decodeField(parts[6]);
        quest.dibuat = decodeField(parts[7]);
        quest.diubah = decodeField(parts[8]);
        if (quest.id.isEmpty()) {
            return null;
        }
        return quest;
    }

    static String encodeQuest(Quest quest) {
        String deskripsi = quest.deskripsi == null ? "" : quest.deskripsi;
        if (deskripsi.length() > 1500) {
            deskripsi = deskripsi.substring(0, 1500);
        }
        String[] fields = {quest.id, quest.slotId, quest.judul, deskripsi,
                quest.pemberi, quest.prioritas, quest.status, quest.dibuat,
                quest.diubah};
        StringBuilder builder = new StringBuilder(QUEST_PREFIX);
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                builder.append('|');
            }
            builder.append(encodeField(fields[i] == null ? "" : fields[i]));
        }
        return builder.toString();
    }

    /**
     * All quests in the (epoch-filtered) message list, latest diubah
     * winning per quest id, newest activity first. Every server message
     * id carrying a quest is remembered so delete can remove them all.
     */
    static List<Quest> decodeQuests(List<Msg> messages) {
        Map<String, Quest> byId = new LinkedHashMap<>();
        for (Msg msg : messages) {
            Quest quest = decodeQuest(msg);
            if (quest == null) {
                continue;
            }
            Quest existing = byId.get(quest.id);
            if (existing == null) {
                quest.messageIds.add(msg.id);
                byId.put(quest.id, quest);
            } else {
                existing.messageIds.add(msg.id);
                if (compareTimestamp(quest.diubah, existing.diubah) >= 0) {
                    quest.messageIds.clear();
                    quest.messageIds.addAll(existing.messageIds);
                    byId.put(quest.id, quest);
                }
            }
        }
        List<Quest> result = new ArrayList<>(byId.values());
        result.sort((a, b) -> compareTimestamp(b.diubah, a.diubah));
        return result;
    }

    /** Numeric timestamps compare numerically, others lexicographically. */
    static int compareTimestamp(String a, String b) {
        Long la = parseLongOrNull(a);
        Long lb = parseLongOrNull(b);
        if (la != null && lb != null) {
            return Long.compare(la, lb);
        }
        return String.valueOf(a).compareTo(String.valueOf(b));
    }

    private static Long parseLongOrNull(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String encodeField(String value) {
        return Base64.encodeToString(
                value.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static String decodeField(String value) {
        try {
            byte[] bytes = Base64.decode(value.trim(), Base64.DEFAULT);
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------------
    // Attachment marker + display text
    // ------------------------------------------------------------------

    /** Attachment from a trailing [[MG-FILE:id|kategori|nama]] line. */
    static Attachment attachmentOf(String text) {
        List<Attachment> all = attachmentsOf(text);
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    /**
     * Every [[MG-FILE:id|kategori|nama]] marker in the text, in
     * order. Malformed markers (no closing ]], missing fields, empty
     * id) are skipped as attachments but still stripped from the
     * display text by stripFileMarker, so raw marker text is never
     * shown in a bubble.
     */
    static List<Attachment> attachmentsOf(String text) {
        List<Attachment> result = new ArrayList<>();
        if (text == null) {
            return result;
        }
        int from = 0;
        while (true) {
            int start = text.indexOf(FILE_MARKER_PREFIX, from);
            if (start < 0) {
                break;
            }
            int end = text.indexOf("]]", start);
            if (end < 0) {
                break;
            }
            String inner = text.substring(
                    start + FILE_MARKER_PREFIX.length(), end);
            String[] parts = inner.split("\\|", -1);
            if (parts.length >= 3 && !parts[0].trim().isEmpty()) {
                Attachment attachment = new Attachment();
                attachment.id = parts[0].trim();
                attachment.kategori = parts[1].trim();
                // Nama may itself contain '|'; keep the remainder whole.
                StringBuilder nama = new StringBuilder(parts[2]);
                for (int i = 3; i < parts.length; i++) {
                    nama.append('|').append(parts[i]);
                }
                attachment.nama = nama.toString().trim();
                if (attachment.nama.isEmpty()) {
                    attachment.nama = "file";
                }
                result.add(attachment);
            }
            from = end + 2;
        }
        return result;
    }

    static String fileMarker(String id, String kategori, String nama) {
        String safeNama = nama == null ? "file"
                : nama.replace("]]", "").replace("\n", " ").trim();
        return FILE_MARKER_PREFIX + id + "|" + kategori + "|"
                + safeNama + "]]";
    }

    /** Text with every attachment marker removed. */
    static String stripFileMarker(String text) {
        if (text == null || !text.contains(FILE_MARKER_PREFIX)) {
            return text;
        }
        StringBuilder cleaned = new StringBuilder();
        int from = 0;
        while (true) {
            int start = text.indexOf(FILE_MARKER_PREFIX, from);
            if (start < 0) {
                cleaned.append(text.substring(from));
                break;
            }
            int end = text.indexOf("]]", start);
            if (end < 0) {
                // Unterminated marker: drop it and the rest of its
                // line rather than showing raw marker text.
                cleaned.append(text.substring(from, start));
                int newline = text.indexOf('\n', start);
                if (newline >= 0) {
                    cleaned.append(text.substring(newline));
                }
                break;
            }
            cleaned.append(text.substring(from, start));
            from = end + 2;
        }
        // Collapse blank lines left behind by removed marker lines.
        return cleaned.toString()
                .replaceAll("[ \\t]+\\n", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    /**
     * Human display for a room/DM message: strips [SAYA] / [KE:X] and
     * reports the target (or null) through targetOut[0] when provided.
     */
    static String displayText(String rawText, String[] targetOut) {
        String text = stripFileMarker(stripDmMarker(rawText)).trim();
        if (text.startsWith("[SAYA]")) {
            text = text.substring("[SAYA]".length()).trim();
        }
        if (text.startsWith("[KE:") ) {
            int end = text.indexOf(']');
            if (end > 4) {
                if (targetOut != null && targetOut.length > 0) {
                    targetOut[0] = text.substring(4, end).trim();
                }
                text = text.substring(end + 1).trim();
            }
        }
        return text;
    }

    /** Friendly time for createdAt (epoch ms/s or ISO-ish), else raw. */
    static String formatTime(String createdAt) {
        if (createdAt == null || createdAt.trim().isEmpty()) {
            return "";
        }
        String value = createdAt.trim();
        Long epoch = parseLongOrNull(value);
        if (epoch != null) {
            long ms = epoch < 100000000000L ? epoch * 1000L : epoch;
            return new SimpleDateFormat("d MMM HH:mm",
                    new Locale("id", "ID")).format(new Date(ms));
        }
        String[] patterns = {"yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm:ss"};
        for (String pattern : patterns) {
            try {
                Date date = new SimpleDateFormat(pattern, Locale.US)
                        .parse(value);
                if (date != null) {
                    return new SimpleDateFormat("d MMM HH:mm",
                            new Locale("id", "ID")).format(date);
                }
            } catch (Exception ignored) {
                // Try the next pattern.
            }
        }
        return value.length() > 19 ? value.substring(0, 19) : value;
    }
}
