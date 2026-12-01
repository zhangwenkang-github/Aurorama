#include <jni.h>
#include <cstring>

#include <mpv/client.h>

#include "globals.h"
#include "jni_utils.h"
#include "log.h"

void begin_source_event_barrier(MPVInstance *instance) {
    std::unique_lock<std::mutex> lock(instance->source_event_barrier_mutex);
    instance->source_event_barrier_active.store(true);
    instance->source_event_barrier_condition.wait(
        lock,
        [instance] {
            return instance->source_event_dispatch_inflight.load() == 0;
        });
}

void end_source_event_barrier(MPVInstance *instance) {
    std::lock_guard<std::mutex> lock(instance->source_event_barrier_mutex);
    instance->source_event_barrier_request = 0;
    instance->source_event_barrier_completed = 0;
    instance->source_event_barrier_active.store(false);
    instance->source_event_barrier_condition.notify_all();
}

bool complete_source_event_barrier(MPVInstance *instance, uint64_t reply_userdata) {
    std::unique_lock<std::mutex> lock(instance->source_event_barrier_mutex);
    if (
        instance->source_event_barrier_request == 0 ||
        reply_userdata != instance->source_event_barrier_request
    ) {
        return false;
    }
    instance->source_event_barrier_completed = reply_userdata;
    instance->source_event_barrier_condition.notify_all();
    // A replace creates a new entry. Leave its events in the mpv queue until
    // the command returns that entry's ID and the Java gate has been armed.
    if (instance->hold_events_after_reply) {
        instance->source_event_barrier_condition.wait(lock, [instance, reply_userdata] {
            return instance->source_event_barrier_request != reply_userdata ||
                   instance->event_thread_request_exit.load();
        });
    }
    return true;
}

static bool begin_source_event_dispatch(MPVInstance *instance) {
    std::lock_guard<std::mutex> lock(instance->source_event_barrier_mutex);
    if (instance->source_event_barrier_active.load())
        return false;
    instance->source_event_dispatch_inflight.fetch_add(1);
    return true;
}

static void end_source_event_dispatch(MPVInstance *instance) {
    std::lock_guard<std::mutex> lock(instance->source_event_barrier_mutex);
    instance->source_event_dispatch_inflight.fetch_sub(1);
    instance->source_event_barrier_condition.notify_all();
}

// mpv selects the next playlist entry after this hook, even when opening the
// current one failed. Keep the logical queue intact so the app can retry or
// the user can select another episode. A newer source command takes priority.
static void handle_after_end_file(MPVInstance *instance, mpv_event_hook *hook) {
    if (strcmp(hook->name, "on_after_end_file") == 0) {
        const uint64_t failed = instance->failed_open_command_generation;
        instance->failed_open_command_generation = 0;
        if (failed != 0 && begin_source_event_dispatch(instance)) {
            if (failed == instance->source_command_generation.load()) {
                const char *stop[] = {"stop", "keep-playlist", nullptr};
                const int result = mpv_command(instance->mpv, stop);
                if (result < 0)
                    ALOGE("Could not stop playlist after open error: %s", mpv_error_string(result));
            }
            end_source_event_dispatch(instance);
        }
    }
    mpv_hook_continue(instance->mpv, hook->id);
}


static void sendPropertyUpdateToJava(JNIEnv *env, MPVInstance* instance, mpv_event_property *prop) {
    jstring jprop = env->NewStringUTF(prop->name);
    jstring jvalue = nullptr;
    switch (prop->format) {
    case MPV_FORMAT_NONE:
        env->CallVoidMethod(instance->javaObject, mpv_MPVLib_eventProperty_S, jprop);
        break;
    case MPV_FORMAT_FLAG:
        env->CallVoidMethod(instance->javaObject, mpv_MPVLib_eventProperty_Sb, jprop, *(int*)prop->data);
        break;
    case MPV_FORMAT_INT64:
        env->CallVoidMethod(instance->javaObject, mpv_MPVLib_eventProperty_Sl, jprop, *(int64_t*)prop->data);
        break;
    case MPV_FORMAT_DOUBLE:
        env->CallVoidMethod(instance->javaObject, mpv_MPVLib_eventProperty_Sd, jprop, *(double*)prop->data);
        break;
    case MPV_FORMAT_STRING:
        jvalue = env->NewStringUTF(*(const char**)prop->data);
        env->CallVoidMethod(instance->javaObject, mpv_MPVLib_eventProperty_SS, jprop, jvalue);
        break;
    default:
        ALOGV("sendPropertyUpdateToJava: Unknown property update format received in callback: %d!", prop->format);
        break;
    }
    if (jprop)
        env->DeleteLocalRef(jprop);
    if (jvalue)
        env->DeleteLocalRef(jvalue);
}

static void sendEventToJava(JNIEnv *env, MPVInstance* instance, int event) {
    env->CallVoidMethod(instance->javaObject, mpv_MPVLib_event, event);
}

static void sendEventWithIdentityToJava(
        JNIEnv *env,
        MPVInstance* instance,
        int event,
        int64_t playlist_entry_id,
        int64_t native_generation) {
    env->CallVoidMethod(
        instance->javaObject,
        mpv_MPVLib_eventWithIdentity,
        event,
        playlist_entry_id,
        native_generation);
}

static void sendLogMessageToJava(JNIEnv *env, MPVInstance* instance, mpv_event_log_message *msg) {
    // filter the most obvious cases of invalid utf-8, since Java would choke on it
    const auto invalid_utf8 = [] (unsigned char c) {
        return c == 0xc0 || c == 0xc1 || c >= 0xf5;
    };
    for (int i = 0; msg->text[i]; i++) {
        if (invalid_utf8(static_cast<unsigned char>(msg->text[i])))
            return;
    }

    jstring jprefix = env->NewStringUTF(msg->prefix);
    jstring jtext = env->NewStringUTF(msg->text);

    env->CallVoidMethod(instance->javaObject, mpv_MPVLib_logMessage_SiS,
        jprefix, (jint) msg->log_level, jtext);

    if (jprefix)
        env->DeleteLocalRef(jprefix);
    if (jtext)
        env->DeleteLocalRef(jtext);
}

void *event_thread(void *arg) {
    auto instance = static_cast<MPVInstance*>(arg);
    JNIEnv *env = nullptr;
    acquire_jni_env(instance->vm, &env);
    if (!env) {
        ALOGE("failed to acquire java env");
        return nullptr;
    }

    while (true) {
        mpv_event *mp_event;
        mpv_event_property *mp_property;
        mpv_event_log_message *msg;

        mp_event = mpv_wait_event(instance->mpv, -1.0);

        if (instance->event_thread_request_exit)
            break;

        if (mp_event->event_id == MPV_EVENT_NONE)
            continue;

        if (
            mp_event->event_id == MPV_EVENT_GET_PROPERTY_REPLY &&
            complete_source_event_barrier(instance, mp_event->reply_userdata)
        ) {
            continue;
        }

        switch (mp_event->event_id) {
        case MPV_EVENT_LOG_MESSAGE:
            msg = (mpv_event_log_message*)mp_event->data;
            ALOGV("[%s:%s] %s", msg->prefix, msg->level, msg->text);
            sendLogMessageToJava(env, instance, msg);
            break;
        case MPV_EVENT_PROPERTY_CHANGE:
            mp_property = (mpv_event_property*)mp_event->data;
            sendPropertyUpdateToJava(env, instance, mp_property);
            break;
        case MPV_EVENT_HOOK:
            handle_after_end_file(instance, static_cast<mpv_event_hook*>(mp_event->data));
            break;
        case MPV_EVENT_START_FILE: {
            auto start_file = static_cast<mpv_event_start_file*>(mp_event->data);
            const bool deliver = begin_source_event_dispatch(instance);
            instance->active_playlist_entry_id = start_file->playlist_entry_id;
            instance->active_source_generation = ++instance->next_native_generation;
            instance->active_source_command_generation = instance->source_command_generation.load();
            instance->active_file_loaded = false;
            if (deliver) {
                sendEventWithIdentityToJava(
                    env,
                    instance,
                    mp_event->event_id,
                    instance->active_playlist_entry_id,
                    instance->active_source_generation);
                end_source_event_dispatch(instance);
            }
            break;
        }
        case MPV_EVENT_FILE_LOADED: {
            instance->active_file_loaded = true;
            const bool deliver = begin_source_event_dispatch(instance);
            if (deliver) {
                sendEventWithIdentityToJava(
                    env,
                    instance,
                    mp_event->event_id,
                    instance->active_playlist_entry_id,
                    instance->active_source_generation);
                end_source_event_dispatch(instance);
            }
            break;
        }
        case MPV_EVENT_END_FILE: {
            auto end_file = static_cast<mpv_event_end_file*>(mp_event->data);
            const bool deliver = begin_source_event_dispatch(instance);
            const bool active = end_file->playlist_entry_id == instance->active_playlist_entry_id;
            instance->failed_open_command_generation =
                active && !instance->active_file_loaded &&
                end_file->reason == MPV_END_FILE_REASON_ERROR && end_file->error < 0
                    ? instance->active_source_command_generation : 0;
            if (deliver) {
                sendEventWithIdentityToJava(
                    env,
                    instance,
                    mp_event->event_id,
                    end_file->playlist_entry_id,
                    active ? instance->active_source_generation : 0);
                end_source_event_dispatch(instance);
            }
            if (active) {
                instance->active_playlist_entry_id = 0;
                instance->active_source_generation = 0;
            }
            break;
        }
        default:
            ALOGV("event: %s\n", mpv_event_name(mp_event->event_id));
            sendEventToJava(env, instance, mp_event->event_id);
            break;
        }
    }

    instance->vm->DetachCurrentThread();

    return nullptr;
}
