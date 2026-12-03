package com.example.jenkins.managedfile.model;

import org.jenkinsci.lib.configprovider.model.Config;
import org.kohsuke.stapler.DataBoundConstructor;

import edu.umd.cs.findbugs.annotations.NonNull;

/**
 * Minimal concrete {@link Config}.
 *
 * <p>Do NOT use this as a stand-in when copying or rolling back a Managed
 * File: it has no Descriptor registered, so {@code getProvider()} fails with
 * "class ... is missing its descriptor" and Config File Provider cannot open
 * the edit page. Copies keep the source's concrete type via ConfigCloner
 * instead.</p>
 */
public class SimpleConfig extends Config {

    @DataBoundConstructor
    public SimpleConfig(@NonNull String id, String name, String comment, String content,
                        @NonNull String providerId) {
        super(id, name, comment, content, providerId);
    }

    @Override
    public String toString() {
        return "SimpleConfig{id='" + id + "', name='" + name + "'}";
    }
}
