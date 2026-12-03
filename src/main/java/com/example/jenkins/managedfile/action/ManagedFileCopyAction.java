package com.example.jenkins.managedfile.action;

import com.example.jenkins.managedfile.model.Group;
import com.example.jenkins.managedfile.service.ManagedFileVersionService;
import com.example.jenkins.managedfile.store.GroupStore;
import com.example.jenkins.managedfile.store.VersionStore;
import hudson.Extension;
import hudson.model.Action;
import hudson.model.ModelObject;
import org.jenkinsci.lib.configprovider.model.Config;
import org.jenkinsci.plugins.configfiles.GlobalConfigFiles;
import org.kohsuke.stapler.Stapler;
import org.kohsuke.stapler.StaplerRequest2;

import java.util.List;

/**
 * Backing model for the "Copy as new managed file" form.
 *
 * <p>The source can be either the file's <em>current</em> content
 * ({@code version == 0}) or one specific historical version
 * ({@code version &gt; 0}). This object only prepares data for the view;
 * the actual creation is performed by
 * {@link ManagedFileVersionsAction#doCopyConfig}.</p>
 */
@Extension
public class ManagedFileCopyAction implements Action, ModelObject {

    private final String sourceId;
    private final int version;

    /** Explicit values replayed after a failed POST, so input is not lost. */
    private String newId;
    private String newName;
    private String newComment;
    private String newGroupId;
    private String error;

    public ManagedFileCopyAction() {
        StaplerRequest2 req = Stapler.getCurrentRequest2();
        String id = req == null ? null : req.getParameter("id");
        if (id == null || id.isEmpty()) {
            id = req == null ? null : req.getParameter("sourceId");
        }
        String resolved = null;
        if (id != null && !id.isEmpty()) {
            try {
                VersionStore.validateFileId(id);
                resolved = id;
            } catch (IllegalArgumentException ignore) {
                // Invalid id: the view renders an error instead of a form.
            }
        }
        this.sourceId = resolved;

        int parsed = 0;
        if (req != null) {
            try {
                parsed = Integer.parseInt(req.getParameter("version"));
            } catch (NumberFormatException ignore) {
                parsed = 0;
            }
        }
        this.version = Math.max(0, parsed);
    }

    public String getSourceId() {
        return sourceId;
    }

    public int getVersion() {
        return version;
    }

    public String getVersionLabel() {
        return version > 0 ? "V" + version : "Current";
    }

    public Config getSourceConfig() {
        return sourceId == null ? null : GlobalConfigFiles.get().getById(sourceId);
    }

    public String getSourceName() {
        Config c = getSourceConfig();
        return c == null ? "" : nvl(c.name);
    }

    public String getProviderId() {
        Config c = getSourceConfig();
        return c == null ? "" : nvl(c.getProviderId());
    }

    /** Exact text that will be written into the new managed file. */
    public String getContent() {
        if (sourceId == null) {
            return "";
        }
        if (version > 0) {
            String c = ManagedFileVersionService.getInstance().getVersionContent(sourceId, version);
            return c == null ? "" : c;
        }
        Config c = getSourceConfig();
        return c == null || c.content == null ? "" : c.content;
    }

    /** Suggested id, guaranteed not to collide with an existing managed file. */
    public String getSuggestedId() {
        if (sourceId == null) {
            return "";
        }
        String base = sourceId + "-copy";
        String candidate = base;
        int n = 2;
        GlobalConfigFiles store = GlobalConfigFiles.get();
        while (store.getById(candidate) != null) {
            candidate = base + "-" + (n++);
        }
        return candidate;
    }

    public String getSuggestedName() {
        String name = getSourceName();
        return name.isEmpty() ? "" : name + " (copy)";
    }

    /** Groups offered in the copy form. */
    public List<Group> getGroups() {
        return GroupStore.getInstance().listGroups();
    }

    /** The source file's group, used as the form's default selection. */
    public String getSuggestedGroupId() {
        if (sourceId == null) {
            return "";
        }
        String g = GroupStore.getInstance().getFileGroupId(sourceId);
        return g == null ? "" : g;
    }

    public String getNewId() {
        return newId == null ? getSuggestedId() : newId;
    }

    public String getNewName() {
        return newName == null ? getSuggestedName() : newName;
    }

    public String getNewComment() {
        return newComment == null ? "" : newComment;
    }

    public String getNewGroupId() {
        return newGroupId == null ? getSuggestedGroupId() : newGroupId;
    }

    public String getError() {
        return error == null ? "" : error;
    }

    /** Re-populate the form after a failed POST. */
    public void setSubmitted(String newId, String newName, String newComment, String newGroupId) {
        this.newId = newId;
        this.newName = newName;
        this.newComment = newComment;
        this.newGroupId = newGroupId;
    }

    public void setError(String error) {
        this.error = error;
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    @Override
    public String getDisplayName() {
        return "Copy Managed File";
    }

    @Override
    public String getIconFileName() {
        return "symbol-file plugin-managed-file-version-manager";
    }

    @Override
    public String getUrlName() {
        return "copy";
    }
}
