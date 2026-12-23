package io.github.sureshkrishnab.vaultshield.apphide;

interface IAppHideService {
    void destroy() = 16777114;
    boolean setAppHidden(String packageName, boolean hidden) = 1;
    boolean isAppHidden(String packageName) = 2;
    String[] getDisabledUserPackages() = 3;
}
