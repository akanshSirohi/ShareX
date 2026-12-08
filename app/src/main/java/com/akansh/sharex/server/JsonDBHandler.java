package com.akansh.sharex.server;

import android.util.AtomicFile;
import android.util.Log;

import com.akansh.sharex.common.Constants;
import com.akansh.sharex.common.JsonDBActions;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public class JsonDBHandler {
    private static final Object STORAGE_LOCK = new Object();

    JsonDBHandlerListener jsonDBHandlerListener;
    String appPackageName;
    File pluginFilesDir;
    private boolean development;

    public JsonDBHandler(String appPackageName) {
        this.appPackageName = appPackageName;
    }

    static File safeFile(File directory, String name) {
        if (name == null || name.length() > 180 || !name.matches("[A-Za-z0-9_.-]+")
                || name.equals(".") || name.equals("..")) throw new IllegalArgumentException("Invalid plugin storage filename");
        return new File(directory, name);
    }

    public void setPlugin_package(String plugin_package) {
        this.pluginFilesDir = new File(String.format("/data/data/%s/plugins/plugin_files/%s", appPackageName, plugin_package));
        development = plugin_package.startsWith("dev.");
    }

    public void setJsonDBHandlerListener(JsonDBHandlerListener jsonDBHandlerListener) {
        this.jsonDBHandlerListener = jsonDBHandlerListener;
    }

    public void handleActions(String action, String data) {
        synchronized (STORAGE_LOCK) {
            handleStorageAction(action, data);
        }
    }

    private void handleStorageAction(String action, String data) {
        switch (action) {
            case JsonDBActions.INIT_DB -> {
                try {
                    JSONObject jsonObject = new JSONObject(data);
                    File dbFile = safeFile(pluginFilesDir, jsonObject.getString("db_name") + ".json");
                    boolean ready = dbFile.isFile() && dbFile.length() > 0 || writeFile(dbFile, "{}");
                    this.jsonDBHandlerListener.onJsonDBHandlerResponse(
                            prepare_action(JsonDBActions.INIT_DB_RESULT), ready ? "success" : "fail");
                } catch (Exception e) {
                    Log.w(Constants.LOG_TAG, "Unable to initialize plugin storage", e);
                    this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.INIT_DB_RESULT), "fail");
                }
            }
            case JsonDBActions.INSERT_DATA -> insertData(data, false);
            case JsonDBActions.INSERT_DATA_BULK -> insertData(data, true);
            case JsonDBActions.GET_ALL_DATA -> findAll(data);
            case JsonDBActions.GET_DATA -> find(data);
            case JsonDBActions.UPDATE_DATA -> update(data);
            case JsonDBActions.DELETE_DATA -> delete(data);
        }
    }

    private void insertData(String data, boolean isBulk) {
        try {
            JSONObject jsonObject = new JSONObject(data);
            String db_name = jsonObject.getString("db_name");
            File dbFile = safeFile(pluginFilesDir, db_name + ".json");
            String collection = jsonObject.getString("collection");
            String new_data = jsonObject.getString("new_data");
            JSONObject result_response = new JSONObject();

            if (dbFile.exists()) {
                String dbFileContent = readFile(dbFile);
                JSONObject mainDBJsonObject = new JSONObject(dbFileContent);
                JSONArray collectionArray = mainDBJsonObject.optJSONArray(collection);

                if (collectionArray == null) {
                    collectionArray = new JSONArray();
                    mainDBJsonObject.put(collection, collectionArray);
                }

                JSONArray insertArray = isBulk ? new JSONArray(new_data) : new JSONArray().put(new JSONObject(new_data));
                JSONArray inserted_ids = new JSONArray();

                for (int i = 0; i < insertArray.length(); i++) {
                    JSONObject insertObj = insertArray.getJSONObject(i);
                    collectionArray.put(insertObj);
                    if (insertObj.has("_uuid")) {
                        inserted_ids.put(insertObj.getString("_uuid"));
                    }
                }

                mainDBJsonObject.put(collection, collectionArray);

                boolean res = writeFile(dbFile, mainDBJsonObject.toString());
                result_response.put("status", res ? "success" : "fail");

                if (inserted_ids.length() > 0) {
                    result_response.put("inserted_uuid", inserted_ids);
                }
            }else {
                result_response.put("status","fail");
            }
            this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.INSERT_DATA_RESULT), result_response.toString());
        } catch (Exception e) {
            Log.d(Constants.LOG_TAG, "Insert Data Error: " + e.getMessage());
            this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.INSERT_DATA_RESULT), "{\"status\":\"fail\"}");
        }
    }

    private void findAll(String data) {
        try {
            JSONObject jsonObject = new JSONObject(data);
            JSONArray collectionArray = readCollectionFromDB(jsonObject.getString("db_name"), jsonObject.getString("collection"));
            JSONObject result_response = new JSONObject();
            result_response.put("status", "success");
            result_response.put("data", collectionArray);
            this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.GET_ALL_DATA_RESULT), result_response.toString());
            return;
        } catch (Exception e) {
            Log.d(Constants.LOG_TAG, "Get Collection Error: " + e.getMessage());
        }
        this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.GET_ALL_DATA_RESULT), "{\"status\":\"fail\"}");
    }

    private void find(String data) {
        try {
            JSONObject jsonObject = new JSONObject(data);
            String db_name = jsonObject.getString("db_name");
            String collection = jsonObject.getString("collection");
            String query = jsonObject.getString("query");
            JSONArray collectionArray = readCollectionFromDB(db_name, collection);
            String result = JsonPath.read(collectionArray.toString(), query).toString();
            JSONObject result_response = new JSONObject();
            result_response.put("status", "success");
            result_response.put("data", result);
            this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.GET_DATA_RESULT), result_response.toString());
        }catch (Exception e){
            Log.d(Constants.LOG_TAG, "Find Error: "+e.getMessage());
            this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.GET_DATA_RESULT), "{\"status\":\"fail\"}");
        }
    }

    private void update(String data) {
        try {
            JSONObject jsonObject = new JSONObject(data);
            String db_name = jsonObject.getString("db_name");
            String collection = jsonObject.getString("collection");
            String query = jsonObject.getString("query");
            JSONArray update = jsonObject.getJSONArray("update");

            File dbFile = safeFile(pluginFilesDir, db_name + ".json");
            String dbFileContent = readFile(dbFile);
            JSONObject mainDBJsonObject = new JSONObject(dbFileContent);
            JSONArray collectionArray = mainDBJsonObject.optJSONArray(collection);

            JSONObject result_response = new JSONObject();

            if(collectionArray == null) {
                // return error, no collection found
                result_response.put("status", "fail");
                result_response.put("msg", "No collection found!");
                this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.UPDATE_DATA_RESULT), result_response.toString());
                return;
            }

            DocumentContext collections_doc = JsonPath.parse(collectionArray.toString());

            for (int i = 0; i < update.length(); i++) {
                String[] update_command = update.getString(i).split(":");
                String update_sub_query = "." + update_command[0];
                String update_data = update_command[1];
                DocumentContext ctx = collections_doc.set(query + update_sub_query, update_data);
            }
            mainDBJsonObject.put(collection, new JSONArray(collections_doc.jsonString()));
            boolean res = writeFile(dbFile, mainDBJsonObject.toString());
            if(res) {
                result_response.put("status", "success");
            }else{
                result_response.put("status", "fail");
                result_response.put("msg", "DB Write error!");
            }
            this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.UPDATE_DATA_RESULT), result_response.toString());
        }catch (Exception e){
            Log.d(Constants.LOG_TAG, "Update Error: "+e.getMessage());
            this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.UPDATE_DATA_RESULT), "{\"status\":\"fail\"}");
        }
    }

    private void delete(String data) {
        try {
            JSONObject jsonObject = new JSONObject(data);
            String db_name = jsonObject.getString("db_name");
            String collection = jsonObject.getString("collection");
            String query = jsonObject.getString("query");

            File dbFile = safeFile(pluginFilesDir, db_name + ".json");
            String dbFileContent = readFile(dbFile);
            JSONObject mainDBJsonObject = new JSONObject(dbFileContent);
            JSONArray collectionArray = mainDBJsonObject.optJSONArray(collection);

            JSONObject result_response = new JSONObject();
            if(collectionArray == null) {
                // return error, no collection found
                result_response.put("status", "fail");
                result_response.put("msg", "No collection found!");
                this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.DELETE_DATA_RESULT), result_response.toString());
                return;
            }
            DocumentContext collections_doc = JsonPath.parse(collectionArray.toString());
            collections_doc.delete(query);
            mainDBJsonObject.put(collection, new JSONArray(collections_doc.jsonString()));
            boolean res = writeFile(dbFile, mainDBJsonObject.toString());
            if(res) {
                result_response.put("status", "success");
            }else{
                result_response.put("status", "fail");
                result_response.put("msg", "DB Write error!");
            }
            this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.DELETE_DATA_RESULT), result_response.toString());
        }catch (Exception e){
            Log.d(Constants.LOG_TAG, "Delete Error: "+e.getMessage());
            this.jsonDBHandlerListener.onJsonDBHandlerResponse(prepare_action(JsonDBActions.DELETE_DATA_RESULT), "{\"status\":\"fail\"}");
        }
    }


    private JSONArray readCollectionFromDB(String db_name, String collection) {
        try {
            File dbFile = safeFile(pluginFilesDir, db_name + ".json");
            if (dbFile.exists()) {
                String dbFileContent = readFile(dbFile);
                JSONObject mainDBJsonObject = new JSONObject(dbFileContent);
                JSONArray collectionArray = mainDBJsonObject.optJSONArray(collection);
                if (collectionArray != null) {
                    return collectionArray;
                }
            }
        }catch (Exception e){
            Log.d(Constants.LOG_TAG, "Read Collection Error: "+e.getMessage());
        }
        return new JSONArray();
    }

    private String readFile(File file) throws IOException {
        AtomicFile data = new AtomicFile(file);
        int maximum = development ? DevelopmentStorage.MAX_FILE_BYTES : Integer.MAX_VALUE;
        if (file.length() > maximum) throw new IOException("Development plugin file exceeds the storage limit");
        try (InputStream input = data.openRead(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (count > maximum - output.size()) throw new IOException("Plugin file exceeds the storage limit");
                output.write(buffer, 0, count);
            }
            return output.size() == 0 ? "{}" : new String(output.toByteArray(), StandardCharsets.UTF_8);
        } catch (FileNotFoundException error) {
            if (file.exists()) throw error;
            return "{}";
        }
    }

    private boolean writeFile(File file, String data) {
        AtomicFile target = new AtomicFile(file);
        FileOutputStream output = null;
        try {
            byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
            if (development && !DevelopmentStorage.canWrite(pluginFilesDir.getParentFile(), file, bytes.length)) {
                Log.w(Constants.LOG_TAG, "Development plugin storage limit reached");
                return false;
            }
            output = target.startWrite();
            output.write(bytes);
            output.getFD().sync();
            target.finishWrite(output);
            return file.isFile() && file.length() == bytes.length;
        } catch (IOException | RuntimeException error) {
            if (output != null) target.failWrite(output);
            Log.w(Constants.LOG_TAG, "Unable to write plugin storage", error);
            return false;
        }
    }

    public boolean createJsonFile(String fileName, String fileData) {
        synchronized (STORAGE_LOCK) {
            try {
                return writeFile(jsonFile(fileName), fileData);
            } catch (IllegalArgumentException error) {
                Log.w(Constants.LOG_TAG, "Invalid plugin file", error);
                return false;
            }
        }
    }

    public String readJsonFile(String fileName) {
        synchronized (STORAGE_LOCK) {
            try {
                return readFile(jsonFile(fileName));
            } catch (IOException | IllegalArgumentException error) {
                Log.w(Constants.LOG_TAG, "Unable to read plugin file", error);
                return "{}";
            }
        }
    }

    private File jsonFile(String name) {
        String filename = name.endsWith(".json") ? name : name + ".json";
        return safeFile(new File(pluginFilesDir, "json_files"), filename);
    }

    private String prepare_action(String action) {
        return "db_action_" + action;
    }

    public interface JsonDBHandlerListener {
        void onJsonDBHandlerResponse(String action, String data);
    }
}
