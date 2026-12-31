package io.github.libxposed.service;

import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import io.github.chaosz.harmonysystemui.core.Compatibility;
import io.github.chaosz.harmonysystemui.core.Settings;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;

/** In-process service fixture. No provider binding, framework installation, or external IPC. */
public final class LocalSettingsHarness extends IXposedService.Stub {
    public int api = 102;
    public long features = PROP_CAP_SYSTEM | PROP_CAP_REMOTE;
    public int state = HookedProcess.TARGET_STATE_UP_TO_DATE;
    public boolean scoped = true, failWrite, failedRead;
    public int reads, writes, queries;
    public final Map<String, Object> values = new HashMap<>();

    public XposedService service() {
        // Exercise real generated AIDL marshaling on the fixture's own Binder.
        android.os.Binder loopback = new android.os.Binder() {
            @Override protected boolean onTransact(int code, android.os.Parcel data, android.os.Parcel reply, int flags)
                    throws RemoteException {
                return LocalSettingsHarness.this.onTransact(code,data,reply,flags);
            }
        };
        return new XposedService(Stub.asInterface(loopback));
    }

    @Override public int getApiVersion() { return api; }
    @Override public long getFrameworkProperties() { return features; }
    @Override public List<String> getScope() { return scoped ? List.of(Compatibility.PACKAGE) : List.of(); }
    @Override public List<HookedProcess> getRunningTargets() {
        queries++;
        if (api < 102) throw new AssertionError("API 101 target query");
        if (state == -2) return null;
        HookedProcess other = new HookedProcess();
        other.processName = Compatibility.PACKAGE + ":other";
        other.state = HookedProcess.TARGET_STATE_UP_TO_DATE;
        if (state == -1) return List.of(other);
        HookedProcess host = new HookedProcess();
        host.processName = Compatibility.PACKAGE;
        host.state = state;
        return List.of(other,host);
    }

    @Override public Bundle requestRemotePreferences(String group) throws RemoteException {
        if (!Settings.GROUP.equals(group)) throw new AssertionError("group");
        reads++;
        if (failedRead) throw new RemoteException("sample read");
        Bundle bundle = new Bundle();
        bundle.putSerializable("map",new HashMap<>(values));
        return bundle;
    }

    @SuppressWarnings("unchecked")
    @Override public void updateRemotePreferences(String group,Bundle bundle) throws RemoteException {
        if (!Settings.GROUP.equals(group)) throw new AssertionError("group");
        writes++;
        if (failWrite) throw new RemoteException("sample rejection");
        if (bundle.getBoolean("clear")) throw new AssertionError("unexpected clear");
        values.keySet().removeAll(bundle.getSerializable("delete",HashSet.class));
        values.putAll(bundle.getSerializable("put",HashMap.class));
    }

    @Override public String getFrameworkName(){throw new AssertionError();}
    @Override public String getFrameworkVersion(){throw new AssertionError();}
    @Override public long getFrameworkVersionCode(){throw new AssertionError();}
    @Override public void requestScope(List<String> names,IXposedScopeCallback cb){throw new AssertionError();}
    @Override public void removeScope(List<String> names){throw new AssertionError();}
    @Override public void hotReloadModule(long id,Bundle b,IHotReloadCallback cb){throw new AssertionError();}
    @Override public void deleteRemotePreferences(String group){throw new AssertionError();}
    @Override public String[] listRemoteFiles(){throw new AssertionError();}
    @Override public ParcelFileDescriptor openRemoteFile(String name){throw new AssertionError();}
    @Override public boolean deleteRemoteFile(String name){throw new AssertionError();}
}
