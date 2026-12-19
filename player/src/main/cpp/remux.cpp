#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <chrono>
#include <mutex>
#include <string>
#include <unordered_set>
#include <vector>

extern "C" {
    #include <libavcodec/avcodec.h>
    #include <libavcodec/codec_id.h>
    #include <libavformat/avformat.h>
    #include <libavformat/avio.h>
    #include <libavutil/avutil.h>
    #include <libavutil/dict.h>
    #include <libavutil/mathematics.h>
    #include <libavutil/rational.h>
}

#include "log.h"

namespace {

std::mutex g_cancel_mutex;
std::unordered_set<int64_t> g_cancelled_jobs;

struct InterruptState {
    int64_t jobId;
};

int interrupt_cb(void *opaque) {
    if (!opaque) return 0;
    auto *state = static_cast<InterruptState *>(opaque);
    if (state->jobId <= 0) return 0;
    std::lock_guard<std::mutex> lock(g_cancel_mutex);
    return g_cancelled_jobs.count(state->jobId) > 0 ? 1 : 0;
}

bool is_job_cancelled(int64_t jobId) {
    if (jobId <= 0) return false;
    std::lock_guard<std::mutex> lock(g_cancel_mutex);
    return g_cancelled_jobs.count(jobId) > 0;
}

void clear_job_cancelled(int64_t jobId) {
    if (jobId <= 0) return;
    std::lock_guard<std::mutex> lock(g_cancel_mutex);
    g_cancelled_jobs.erase(jobId);
}

bool is_http_url(const char *url) {
    if (!url) return false;
    return strncasecmp(url, "http://", 7) == 0 || strncasecmp(url, "https://", 8) == 0;
}

void build_input_options(const char *url, const char *headersRaw, AVDictionary **opts) {
    if (!opts) return;
    av_dict_set(opts, "protocol_whitelist", "file,http,https,tcp,tls,crypto,data,pipe,fd,android", 0);
    if (!is_http_url(url)) return;

    av_dict_set(opts, "allowed_extensions", "ALL", 0);
    av_dict_set(opts, "reconnect", "1", 0);
    av_dict_set(opts, "reconnect_streamed", "1", 0);
    av_dict_set(opts, "reconnect_delay_max", "4", 0);
    av_dict_set(opts, "rw_timeout", "15000000", 0);

    std::string userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    std::string otherHeaders;

    if (headersRaw && headersRaw[0] != '\0') {
        std::string raw(headersRaw);
        size_t pos = 0;
        while (pos < raw.size()) {
            size_t end = raw.find('\n', pos);
            if (end == std::string::npos) end = raw.size();
            std::string line = raw.substr(pos, end - pos);
            if (!line.empty() && line.back() == '\r') {
                line.pop_back();
            }
            size_t colon = line.find(':');
            if (colon != std::string::npos) {
                std::string k = line.substr(0, colon);
                std::string v = line.substr(colon + 1);
                while (!k.empty() && k.back() == ' ') k.pop_back();
                while (!v.empty() && v.front() == ' ') v.erase(v.begin());
                if (!k.empty() && !v.empty()) {
                    if (strcasecmp(k.c_str(), "user-agent") == 0) {
                        userAgent = v;
                    } else {
                        otherHeaders += k + ": " + v + "\r\n";
                    }
                }
            }
            pos = end + 1;
        }
    }

    av_dict_set(opts, "user_agent", userAgent.c_str(), 0);
    if (!otherHeaders.empty()) {
        av_dict_set(opts, "headers", otherHeaders.c_str(), 0);
    }
}

bool is_mkv_supported_subtitle_codec(enum AVCodecID id) {
    switch (id) {
        case AV_CODEC_ID_SRT:
        case AV_CODEC_ID_SUBRIP:
        case AV_CODEC_ID_ASS:
        case AV_CODEC_ID_SSA:
        case AV_CODEC_ID_TEXT:
        case AV_CODEC_ID_WEBVTT:
        case AV_CODEC_ID_HDMV_PGS_SUBTITLE:
        case AV_CODEC_ID_DVD_SUBTITLE:
        case AV_CODEC_ID_DVB_SUBTITLE:
            return true;
        default:
            return false;
    }
}

struct InputSource {
    AVFormatContext *ctx = nullptr;
    InterruptState intState{0};
    std::vector<int> streamMap;
};

int64_t stream_duration_ms(AVFormatContext *ctx) {
    if (!ctx) return 0;
    if (ctx->duration > 0 && ctx->duration != AV_NOPTS_VALUE) {
        return (ctx->duration * 1000LL) / AV_TIME_BASE;
    }
    int64_t best = 0;
    for (unsigned int i = 0; i < ctx->nb_streams; ++i) {
        AVStream *st = ctx->streams[i];
        if (st && st->duration > 0 && st->duration != AV_NOPTS_VALUE) {
            int64_t ms = av_rescale_q(st->duration, st->time_base, AVRational{1, 1000});
            if (ms > best) best = ms;
        }
    }
    return best;
}

} // namespace

extern "C" {

JNIEXPORT jlongArray JNICALL
Java_wot_kairo_player_ffmpeg_FfmpegRemuxer_nativeProbe(
    JNIEnv *env,
    jobject /* thiz */,
    jstring jUrl,
    jstring jHeaders
) {
    if (!jUrl) return nullptr;
    const char *url = env->GetStringUTFChars(jUrl, nullptr);
    const char *headers = jHeaders ? env->GetStringUTFChars(jHeaders, nullptr) : "";

    AVFormatContext *ctx = avformat_alloc_context();
    if (!ctx) {
        env->ReleaseStringUTFChars(jUrl, url);
        if (jHeaders) env->ReleaseStringUTFChars(jHeaders, headers);
        return nullptr;
    }

    AVDictionary *opts = nullptr;
    build_input_options(url, headers, &opts);

    int ret = avformat_open_input(&ctx, url, nullptr, &opts);
    av_dict_free(&opts);

    env->ReleaseStringUTFChars(jUrl, url);
    if (jHeaders) env->ReleaseStringUTFChars(jHeaders, headers);

    if (ret < 0) {
        avformat_free_context(ctx);
        return nullptr;
    }

    avformat_find_stream_info(ctx, nullptr);

    int64_t durationMs = stream_duration_ms(ctx);
    int64_t bitrateBps = ctx->bit_rate > 0 ? ctx->bit_rate : 0;
    if (bitrateBps <= 0) {
        for (unsigned int i = 0; i < ctx->nb_streams; ++i) {
            if (ctx->streams[i]->codecpar->bit_rate > 0) {
                bitrateBps += ctx->streams[i]->codecpar->bit_rate;
            }
        }
    }

    avformat_close_input(&ctx);

    jlong vals[2] = {durationMs, bitrateBps};
    jlongArray out = env->NewLongArray(2);
    if (out) {
        env->SetLongArrayRegion(out, 0, 2, vals);
    }
    return out;
}

JNIEXPORT jobjectArray JNICALL
Java_wot_kairo_player_ffmpeg_FfmpegRemuxer_nativeProbeChapters(
    JNIEnv *env,
    jobject /* thiz */,
    jstring jUrl,
    jstring jHeaders
) {
    if (!jUrl) return nullptr;
    const char *url = env->GetStringUTFChars(jUrl, nullptr);
    const char *headers = jHeaders ? env->GetStringUTFChars(jHeaders, nullptr) : "";

    AVFormatContext *ctx = avformat_alloc_context();
    if (!ctx) {
        env->ReleaseStringUTFChars(jUrl, url);
        if (jHeaders) env->ReleaseStringUTFChars(jHeaders, headers);
        return nullptr;
    }

    AVDictionary *opts = nullptr;
    build_input_options(url, headers, &opts);
    av_dict_set(&opts, "probesize", "524288", 0);
    av_dict_set(&opts, "analyzeduration", "1000000", 0);

    int ret = avformat_open_input(&ctx, url, nullptr, &opts);
    av_dict_free(&opts);

    env->ReleaseStringUTFChars(jUrl, url);
    if (jHeaders) env->ReleaseStringUTFChars(jHeaders, headers);

    if (ret < 0) {
        avformat_free_context(ctx);
        return nullptr;
    }

    if (ctx->nb_chapters == 0) {
        avformat_find_stream_info(ctx, nullptr);
    }

    jclass stringClass = env->FindClass("java/lang/String");
    if (!stringClass) {
        avformat_close_input(&ctx);
        return nullptr;
    }

    jsize count = static_cast<jsize>(ctx->nb_chapters);
    jobjectArray result = env->NewObjectArray(count, stringClass, nullptr);
    if (result) {
        AVRational msBase{1, 1000};
        for (unsigned int i = 0; i < ctx->nb_chapters; ++i) {
            AVChapter *ch = ctx->chapters[i];
            int64_t startMs = av_rescale_q(ch->start, ch->time_base, msBase);
            int64_t endMs = av_rescale_q(ch->end, ch->time_base, msBase);
            if (startMs < 0) startMs = 0;
            if (endMs < startMs) endMs = startMs;
            AVDictionaryEntry *titleEntry = av_dict_get(ch->metadata, "title", nullptr, 0);
            std::string title = (titleEntry && titleEntry->value) ? titleEntry->value : ("Chapter " + std::to_string(i + 1));
            for (char &c : title) {
                if (c == '\t' || c == '\n' || c == '\r') c = ' ';
            }
            std::string line = std::to_string(startMs) + "\t" + std::to_string(endMs) + "\t" + title;
            jstring jLine = env->NewStringUTF(line.c_str());
            if (jLine) {
                env->SetObjectArrayElement(result, static_cast<jsize>(i), jLine);
                env->DeleteLocalRef(jLine);
            }
        }
    }

    avformat_close_input(&ctx);
    return result;
}

JNIEXPORT void JNICALL
Java_wot_kairo_player_ffmpeg_FfmpegRemuxer_nativeCancel(
    JNIEnv * /* env */,
    jobject /* thiz */,
    jlong jobId
) {
    if (jobId <= 0) return;
    std::lock_guard<std::mutex> lock(g_cancel_mutex);
    g_cancelled_jobs.insert(jobId);
}

JNIEXPORT jint JNICALL
Java_wot_kairo_player_ffmpeg_FfmpegRemuxer_nativeRemux(
    JNIEnv *env,
    jobject /* thiz */,
    jlong jobId,
    jstring jVideoUrl,
    jstring jAudioUrl,
    jobjectArray jSubPaths,
    jobjectArray jSubLangs,
    jstring jHeaders,
    jstring jOutputPath,
    jobject jCallback
) {
    if (!jVideoUrl || !jOutputPath) return -1;

    const char *videoUrl = env->GetStringUTFChars(jVideoUrl, nullptr);
    const char *audioUrl = jAudioUrl ? env->GetStringUTFChars(jAudioUrl, nullptr) : "";
    const char *headers = jHeaders ? env->GetStringUTFChars(jHeaders, nullptr) : "";
    const char *outputPath = env->GetStringUTFChars(jOutputPath, nullptr);

    std::string videoUrlStr(videoUrl ? videoUrl : "");
    std::string audioUrlStr(audioUrl ? audioUrl : "");
    std::string headersStr(headers ? headers : "");
    std::string outputPathStr(outputPath ? outputPath : "");

    env->ReleaseStringUTFChars(jVideoUrl, videoUrl);
    if (jAudioUrl) env->ReleaseStringUTFChars(jAudioUrl, audioUrl);
    if (jHeaders) env->ReleaseStringUTFChars(jHeaders, headers);
    env->ReleaseStringUTFChars(jOutputPath, outputPath);

    std::vector<std::string> subPaths;
    std::vector<std::string> subLangs;
    if (jSubPaths) {
        jsize n = env->GetArrayLength(jSubPaths);
        jsize langLen = jSubLangs ? env->GetArrayLength(jSubLangs) : 0;
        for (jsize i = 0; i < n; ++i) {
            auto js = (jstring) env->GetObjectArrayElement(jSubPaths, i);
            if (js) {
                const char *p = env->GetStringUTFChars(js, nullptr);
                std::string pStr(p ? p : "");
                env->ReleaseStringUTFChars(js, p);
                env->DeleteLocalRef(js);

                std::string lStr = "und";
                if (jSubLangs && i < langLen) {
                    auto jl = (jstring) env->GetObjectArrayElement(jSubLangs, i);
                    if (jl) {
                        const char *l = env->GetStringUTFChars(jl, nullptr);
                        if (l && l[0] != '\0') lStr = l;
                        env->ReleaseStringUTFChars(jl, l);
                        env->DeleteLocalRef(jl);
                    }
                }
                if (!pStr.empty()) {
                    subPaths.push_back(pStr);
                    subLangs.push_back(lStr);
                }
            }
        }
    }

    jmethodID onProgressMethod = nullptr;
    if (jCallback) {
        jclass cbCls = env->GetObjectClass(jCallback);
        if (cbCls) {
            onProgressMethod = env->GetMethodID(cbCls, "onProgress", "(FJJ)V");
            env->DeleteLocalRef(cbCls);
        }
    }

    int exitCode = -1;
    AVFormatContext *outCtx = nullptr;
    std::vector<InputSource> inputs;
    std::vector<AVRational> outStreamInputTimeBases;
    bool headerWritten = false;
    bool useSeparateAudio = !audioUrlStr.empty();

    auto cleanup = [&]() {
        if (headerWritten && outCtx && exitCode == 0) {
            av_write_trailer(outCtx);
        }
        if (outCtx) {
            if (outCtx->pb && !(outCtx->oformat->flags & AVFMT_NOFILE)) {
                avio_closep(&outCtx->pb);
            }
            avformat_free_context(outCtx);
            outCtx = nullptr;
        }
        for (auto &inp : inputs) {
            if (inp.ctx) {
                avformat_close_input(&inp.ctx);
            }
        }
        clear_job_cancelled(jobId);
    };

    if (is_job_cancelled(jobId)) {
        clear_job_cancelled(jobId);
        return -2;
    }

    // Open primary video input
    {
        InputSource src;
        src.intState.jobId = jobId;
        src.ctx = avformat_alloc_context();
        if (!src.ctx) {
            cleanup();
            return -1;
        }
        src.ctx->interrupt_callback.callback = interrupt_cb;
        src.ctx->interrupt_callback.opaque = &src.intState;

        AVDictionary *opts = nullptr;
        build_input_options(videoUrlStr.c_str(), headersStr.c_str(), &opts);
        int ret = avformat_open_input(&src.ctx, videoUrlStr.c_str(), nullptr, &opts);
        av_dict_free(&opts);
        if (ret < 0) {
            avformat_free_context(src.ctx);
            src.ctx = nullptr;
            exitCode = is_job_cancelled(jobId) ? -2 : -1;
            cleanup();
            return exitCode;
        }
        if (avformat_find_stream_info(src.ctx, nullptr) < 0) {
            ALOGE("remux: find_stream_info failed on primary input");
        }
        src.streamMap.assign(src.ctx->nb_streams, -1);
        inputs.push_back(std::move(src));
    }

    int64_t totalDurationMs = stream_duration_ms(inputs[0].ctx);

    // Optional separate audio input
    if (useSeparateAudio) {
        InputSource audioSrc;
        audioSrc.intState.jobId = jobId;
        audioSrc.ctx = avformat_alloc_context();
        if (audioSrc.ctx) {
            audioSrc.ctx->interrupt_callback.callback = interrupt_cb;
            audioSrc.ctx->interrupt_callback.opaque = &audioSrc.intState;
            AVDictionary *opts = nullptr;
            build_input_options(audioUrlStr.c_str(), headersStr.c_str(), &opts);
            int ret = avformat_open_input(&audioSrc.ctx, audioUrlStr.c_str(), nullptr, &opts);
            av_dict_free(&opts);
            if (ret >= 0) {
                avformat_find_stream_info(audioSrc.ctx, nullptr);
                audioSrc.streamMap.assign(audioSrc.ctx->nb_streams, -1);
                inputs.push_back(std::move(audioSrc));
            } else {
                avformat_free_context(audioSrc.ctx);
                if (is_job_cancelled(jobId)) {
                    exitCode = -2;
                    cleanup();
                    return -2;
                }
                useSeparateAudio = false;
            }
        }
    }

    // Optional external subtitles
    size_t firstSubInputIdx = inputs.size();
    for (size_t i = 0; i < subPaths.size(); ++i) {
        InputSource subSrc;
        subSrc.intState.jobId = jobId;
        subSrc.ctx = avformat_alloc_context();
        if (!subSrc.ctx) continue;
        subSrc.ctx->interrupt_callback.callback = interrupt_cb;
        subSrc.ctx->interrupt_callback.opaque = &subSrc.intState;

        int ret = avformat_open_input(&subSrc.ctx, subPaths[i].c_str(), nullptr, nullptr);
        if (ret >= 0) {
            avformat_find_stream_info(subSrc.ctx, nullptr);
            subSrc.streamMap.assign(subSrc.ctx->nb_streams, -1);
            inputs.push_back(std::move(subSrc));
        } else {
            avformat_free_context(subSrc.ctx);
        }
    }

    if (is_job_cancelled(jobId)) {
        exitCode = -2;
        cleanup();
        return -2;
    }

    if (avformat_alloc_output_context2(&outCtx, nullptr, "matroska", outputPathStr.c_str()) < 0 || !outCtx) {
        ALOGE("remux: failed to alloc matroska output context");
        cleanup();
        return -1;
    }

    auto add_out_stream = [&](AVStream *inStream, const char *forcedLang) -> int {
        AVStream *outStream = avformat_new_stream(outCtx, nullptr);
        if (!outStream) return -1;
        if (avcodec_parameters_copy(outStream->codecpar, inStream->codecpar) < 0) {
            return -1;
        }
        outStream->codecpar->codec_tag = 0;
        outStream->time_base = inStream->time_base;
        av_dict_copy(&outStream->metadata, inStream->metadata, 0);
        if (forcedLang && forcedLang[0] != '\0') {
            av_dict_set(&outStream->metadata, "language", forcedLang, 0);
        }
        return outStream->index;
    };

    // Map primary input streams
    {
        AVFormatContext *vCtx = inputs[0].ctx;
        for (unsigned int i = 0; i < vCtx->nb_streams; ++i) {
            AVStream *st = vCtx->streams[i];
            enum AVMediaType mt = st->codecpar->codec_type;
            if (mt == AVMEDIA_TYPE_VIDEO) {
                inputs[0].streamMap[i] = add_out_stream(st, nullptr);
            } else if (mt == AVMEDIA_TYPE_AUDIO && !useSeparateAudio) {
                inputs[0].streamMap[i] = add_out_stream(st, nullptr);
            } else if (mt == AVMEDIA_TYPE_SUBTITLE && is_mkv_supported_subtitle_codec(st->codecpar->codec_id)) {
                inputs[0].streamMap[i] = add_out_stream(st, nullptr);
            }
        }
    }

    // Map separate audio input streams
    if (useSeparateAudio && inputs.size() > 1) {
        AVFormatContext *aCtx = inputs[1].ctx;
        for (unsigned int i = 0; i < aCtx->nb_streams; ++i) {
            AVStream *st = aCtx->streams[i];
            if (st->codecpar->codec_type == AVMEDIA_TYPE_AUDIO) {
                inputs[1].streamMap[i] = add_out_stream(st, nullptr);
            }
        }
    }

    // Map external subtitle inputs
    for (size_t idx = firstSubInputIdx; idx < inputs.size(); ++idx) {
        AVFormatContext *sCtx = inputs[idx].ctx;
        const std::string &lang = subLangs[idx - firstSubInputIdx];
        for (unsigned int i = 0; i < sCtx->nb_streams; ++i) {
            AVStream *st = sCtx->streams[i];
            if (st->codecpar->codec_type == AVMEDIA_TYPE_SUBTITLE &&
                is_mkv_supported_subtitle_codec(st->codecpar->codec_id)) {
                inputs[idx].streamMap[i] = add_out_stream(st, lang.c_str());
                break;
            }
        }
    }

    if (outCtx->nb_streams == 0) {
        ALOGE("remux: no mappable streams in input");
        cleanup();
        return -1;
    }

    // Copy chapters from primary input if present
    if (inputs[0].ctx->nb_chapters > 0) {
        outCtx->chapters = static_cast<AVChapter **>(
            av_calloc(inputs[0].ctx->nb_chapters, sizeof(AVChapter *))
        );
        if (outCtx->chapters) {
            unsigned int chCount = 0;
            for (unsigned int i = 0; i < inputs[0].ctx->nb_chapters; ++i) {
                AVChapter *srcCh = inputs[0].ctx->chapters[i];
                auto *dstCh = static_cast<AVChapter *>(av_mallocz(sizeof(AVChapter)));
                if (!dstCh) break;
                dstCh->id = srcCh->id;
                dstCh->time_base = srcCh->time_base;
                dstCh->start = srcCh->start;
                dstCh->end = srcCh->end;
                av_dict_copy(&dstCh->metadata, srcCh->metadata, 0);
                outCtx->chapters[chCount++] = dstCh;
            }
            outCtx->nb_chapters = chCount;
        }
    }

    if (!(outCtx->oformat->flags & AVFMT_NOFILE)) {
        InterruptState outInt{jobId};
        AVIOInterruptCB cb{interrupt_cb, &outInt};
        if (avio_open2(&outCtx->pb, outputPathStr.c_str(), AVIO_FLAG_WRITE, &cb, nullptr) < 0) {
            ALOGE("remux: avio_open2 failed for %s", outputPathStr.c_str());
            cleanup();
            return -1;
        }
    }

    if (avformat_write_header(outCtx, nullptr) < 0) {
        ALOGE("remux: avformat_write_header failed");
        cleanup();
        return -1;
    }
    headerWritten = true;

    // Multiplex packets from all active inputs ordered monotonically by timestamp when multi-source
    const size_t numInputs = inputs.size();
    std::vector<bool> eof(numInputs, false);
    std::vector<AVPacket *> pending(numInputs, nullptr);
    for (size_t i = 0; i < numInputs; ++i) {
        pending[i] = av_packet_alloc();
    }

    auto read_next_valid_packet = [&](size_t idx) -> bool {
        if (eof[idx]) return false;
        AVFormatContext *ctx = inputs[idx].ctx;
        AVPacket *pkt = pending[idx];
        while (true) {
            av_packet_unref(pkt);
            int r = av_read_frame(ctx, pkt);
            if (r < 0) {
                eof[idx] = true;
                return false;
            }
            if (pkt->stream_index >= 0 &&
                static_cast<size_t>(pkt->stream_index) < inputs[idx].streamMap.size() &&
                inputs[idx].streamMap[pkt->stream_index] >= 0) {
                return true;
            }
        }
    };

    std::vector<bool> hasPacket(numInputs, false);
    for (size_t i = 0; i < numInputs; ++i) {
        hasPacket[i] = read_next_valid_packet(i);
    }

    auto lastCallbackAt = std::chrono::steady_clock::now();
    int64_t lastPosMs = 0;
    AVPacket *writePkt = av_packet_alloc();
    bool cancelled = false;
    bool fatalWriteError = false;

    while (true) {
        if (is_job_cancelled(jobId)) {
            cancelled = true;
            break;
        }

        // Pick input with smallest DTS/PTS in microseconds
        int chosenIdx = -1;
        int64_t bestUs = INT64_MAX;
        for (size_t i = 0; i < numInputs; ++i) {
            if (!hasPacket[i]) continue;
            AVPacket *p = pending[i];
            AVStream *st = inputs[i].ctx->streams[p->stream_index];
            int64_t ts = (p->dts != AV_NOPTS_VALUE) ? p->dts : ((p->pts != AV_NOPTS_VALUE) ? p->pts : 0);
            int64_t us = av_rescale_q(ts, st->time_base, AVRational{1, 1000000});
            if (chosenIdx < 0 || us < bestUs) {
                chosenIdx = static_cast<int>(i);
                bestUs = us;
            }
        }
        if (chosenIdx < 0) break;

        size_t idx = static_cast<size_t>(chosenIdx);
        AVPacket *srcPkt = pending[idx];
        int inStreamIdx = srcPkt->stream_index;
        int outStreamIdx = inputs[idx].streamMap[inStreamIdx];
        AVStream *inStream = inputs[idx].ctx->streams[inStreamIdx];
        AVStream *outStream = outCtx->streams[outStreamIdx];

        av_packet_unref(writePkt);
        av_packet_move_ref(writePkt, srcPkt);
        writePkt->stream_index = outStreamIdx;
        av_packet_rescale_ts(writePkt, inStream->time_base, outStream->time_base);
        writePkt->pos = -1;

        if (writePkt->pts != AV_NOPTS_VALUE) {
            int64_t posMs = av_rescale_q(writePkt->pts, outStream->time_base, AVRational{1, 1000});
            if (posMs > lastPosMs) lastPosMs = posMs;
        }

        int wret = av_interleaved_write_frame(outCtx, writePkt);
        if (wret < 0) {
            if (is_job_cancelled(jobId)) {
                cancelled = true;
                break;
            }
            // Non-fatal single packet glitch shouldn't stop remux unless I/O failed completely
            if (wret == AVERROR(ENOSPC) || wret == AVERROR(EIO)) {
                fatalWriteError = true;
                break;
            }
        }

        hasPacket[idx] = read_next_valid_packet(idx);

        if (jCallback && onProgressMethod) {
            auto now = std::chrono::steady_clock::now();
            auto elapsedMs = std::chrono::duration_cast<std::chrono::milliseconds>(now - lastCallbackAt).count();
            if (elapsedMs >= 300) {
                lastCallbackAt = now;
                int64_t bytesWritten = outCtx->pb ? avio_tell(outCtx->pb) : 0;
                jfloat fraction = 0.0f;
                if (totalDurationMs > 0 && lastPosMs > 0) {
                    fraction = static_cast<jfloat>(static_cast<double>(lastPosMs) / static_cast<double>(totalDurationMs));
                    if (fraction > 0.99f) fraction = 0.99f;
                    if (fraction < 0.0f) fraction = 0.0f;
                }
                env->CallVoidMethod(
                    jCallback,
                    onProgressMethod,
                    fraction,
                    static_cast<jlong>(bytesWritten),
                    static_cast<jlong>(lastPosMs)
                );
            }
        }
    }

    av_packet_free(&writePkt);
    for (AVPacket *p : pending) {
        if (p) av_packet_free(&p);
    }

    if (cancelled || is_job_cancelled(jobId)) {
        exitCode = -2;
    } else if (fatalWriteError) {
        exitCode = -1;
    } else {
        exitCode = 0;
        if (jCallback && onProgressMethod) {
            int64_t bytesWritten = outCtx->pb ? avio_tell(outCtx->pb) : 0;
            env->CallVoidMethod(
                jCallback,
                onProgressMethod,
                static_cast<jfloat>(1.0f),
                static_cast<jlong>(bytesWritten),
                static_cast<jlong>(lastPosMs)
            );
        }
    }

    cleanup();
    return exitCode;
}

} // extern "C"
