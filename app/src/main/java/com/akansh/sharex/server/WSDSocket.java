package com.akansh.sharex.server;

import android.content.Context;

import com.akansh.sharex.common.SocketActions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;

final class WSDSocket {
    public String package_name;
    public String uuid;
    private final ChannelHandlerContext context;
    private final JsonDBHandler jsonDBHandler;
    private final String developmentPackage;
    private WsdSocketListener wsdSocketListener;
    private PluginFiles pluginFiles;
    private ScheduledFuture<?> fileCleanup;

    WSDSocket(ChannelHandlerContext context, Context appContext, String developmentPackage) {
        this.context = context;
        this.developmentPackage = developmentPackage;
        jsonDBHandler = new JsonDBHandler(appContext);
        jsonDBHandler.setJsonDBHandlerListener((action, data) -> {
            JSONObject result = new JSONObject();
            try {
                result.put("action", action);
                result.put("data", data);
                send(result.toString());
            } catch (Exception ignored) { }
        });
    }

    void setWsdSocketListener(WsdSocketListener listener) { wsdSocketListener = listener; }
    void send(String message) { if (context.channel().isActive()) context.writeAndFlush(new TextWebSocketFrame(message)); }
    void close() { context.close(); }

    void onClose() {
        if (fileCleanup != null) fileCleanup.cancel(false);
        if (pluginFiles != null) pluginFiles.close();
        if (wsdSocketListener != null) wsdSocketListener.onRemoveUser(uuid, this);
    }

    void onMessage(String text) {
        try {
            JSONObject jsonObject = new JSONObject(text);
            String action = jsonObject.getString("action");
            if (package_name == null && !SocketActions.INIT_USER.equals(action)) { context.close(); return; }
            switch (action) {
                case SocketActions.INIT_USER:
                    handleSocketUser(jsonObject, true);
                    break;
                case SocketActions.UPDATE_USER_DATA:
                    handleSocketUser(jsonObject, false);
                    break;
                case SocketActions.GET_ALL_USERS:
                    if (wsdSocketListener != null) wsdSocketListener.onAllUsersRequest(this);
                    break;
                case SocketActions.SEND_MSG: {
                    JSONObject data = jsonObject.getJSONObject("data");
                    if (wsdSocketListener != null) wsdSocketListener.onSendMessageToOther(data.getString("uuid"), data.getString("msg"), package_name);
                    break;
                }
                case SocketActions.GET_PUBLIC_DATA_OF_USER: {
                    JSONObject data = jsonObject.getJSONObject("data");
                    if (wsdSocketListener != null) wsdSocketListener.onGetPublicDataOfUser(data.getString("uuid"), this);
                    break;
                }
                case PluginFiles.ACTION:
                    if (pluginFiles == null) {
                        pluginFiles = new PluginFiles(jsonDBHandler.pluginFilesDir);
                        fileCleanup = context.executor().scheduleAtFixedRate(
                                pluginFiles::reapIdleTransfers, 15, 15, TimeUnit.SECONDS);
                    }
                    send(pluginFiles.handle(jsonObject).toString());
                    break;
                case SocketActions.CREATE_JSON_FILE:
                case SocketActions.READ_JSON_FILE:
                    handleLegacyFile(action, jsonObject);
                    break;
                default:
                    if (action.startsWith("db_action_")) jsonDBHandler.handleActions(action.substring("db_action_".length()), jsonObject.getJSONObject("data").toString());
                    break;
            }
        } catch (Exception ignored) { }
    }

    private void handleLegacyFile(String action, JSONObject request) throws Exception {
        boolean create = SocketActions.CREATE_JSON_FILE.equals(action);
        JSONObject response = new JSONObject().put("action", create
                ? SocketActions.RETURN_CREATE_JSON_FILE : SocketActions.RETURN_READ_JSON_FILE);
        if (request.has("requestId")) response.put("requestId", request.get("requestId"));
        JSONObject data = request.optJSONObject("data");
        String filename = data == null ? null : data.optString("filename", null);
        if (create) {
            Object value = data == null ? null : data.opt("data");
            boolean saved = filename != null && (value instanceof JSONObject || value instanceof JSONArray)
                    && jsonDBHandler.createJsonFile(filename, value.toString());
            response.put("result", saved);
        } else {
            response.put("data", filename == null ? "{}" : jsonDBHandler.readJsonFile(filename));
        }
        send(response.toString());
    }

    private void handleSocketUser(JSONObject object, boolean add) throws Exception {
        JSONObject data = object.getJSONObject("data");
        if (add) {
            String requestedPackage = object.getString("package_name");
            if (package_name != null || !requestedPackage.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)*")
                    || (developmentPackage != null && !developmentPackage.equals(requestedPackage))
                    || (developmentPackage == null && requestedPackage.startsWith("dev."))) {
                context.close();
                return;
            }
            String requestedUuid = data.optString("uuid", "");
            JSONObject publicData = data.optJSONObject("public_data");
            if (!requestedUuid.matches("[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}")
                    || publicData == null) {
                context.close();
                return;
            }
            package_name = requestedPackage;
            uuid = requestedUuid;
            jsonDBHandler.setPlugin_package(package_name);
            if (wsdSocketListener != null) wsdSocketListener.onNewUser(new SocketUser(uuid, publicData.toString(), package_name), this);
        } else if (wsdSocketListener != null) {
            wsdSocketListener.onUpdateUserData(data.getJSONObject("public_data").toString(), this);
        }
    }

    interface WsdSocketListener {
        void onNewUser(SocketUser socketUser, WSDSocket socket);
        void onUpdateUserData(String public_data, WSDSocket socket);
        void onAllUsersRequest(WSDSocket socket);
        void onRemoveUser(String uuid, WSDSocket socket);
        void onSendMessageToOther(String receiver_uuid, String message, String sender_package_name);
        void onGetPublicDataOfUser(String uuid, WSDSocket socket);
    }
}
