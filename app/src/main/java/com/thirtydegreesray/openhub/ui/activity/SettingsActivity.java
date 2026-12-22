

package com.thirtydegreesray.openhub.ui.activity;

import android.animation.Animator;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.inject.component.AppComponent;
import com.thirtydegreesray.openhub.mvp.contract.base.IBaseContract;
import com.thirtydegreesray.openhub.ui.activity.base.SingleFragmentActivity;
import com.thirtydegreesray.openhub.ui.fragment.SettingsFragment;
import com.thirtydegreesray.openhub.util.MatrixScreen;
import com.thirtydegreesray.openhub.util.SignOut;
import com.thirtydegreesray.openhub.util.state.AutoAccess;


/**
 * Created on 2017/8/1.
 *
 * @author ThirtyDegreesRay
 */

public class SettingsActivity extends SingleFragmentActivity<IBaseContract.Presenter, SettingsFragment>
        implements SettingsFragment.SettingsCallBack{

    public static void show(@NonNull Activity activity, int requestCode){
        Intent intent = new Intent(activity, SettingsActivity.class);
        activity.startActivityForResult(intent, requestCode);
    }

    View rootLayout;
    @AutoAccess boolean recreated = false;
    // Settings no longer finishes itself when it goes to the background (the old color dialog
    // that could not be saved is gone): Back from a system page returns here.

    @Override
    protected void setupActivityComponent(AppComponent appComponent) {
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarTitle(getString(R.string.settings));
        if (rootLayout instanceof ViewGroup) {
            MatrixScreen.apply(this, (ViewGroup) rootLayout,
                    getString(R.string.matrix_settings_title), getString(R.string.matrix_settings_subtitle));
        }
        if(recreated){
            rootLayout.post(this::startAnimation);
            setResult(Activity.RESULT_OK);
            recreated = false;
        }

    }

    @Override
    protected SettingsFragment createFragment() {
        return new SettingsFragment();
    }

    private void startAnimation(){
        int cx = rootLayout.getWidth() / 2;
        int cy = rootLayout.getHeight() / 2;
        float finalRadius = (float) Math.hypot(cx, cy);
        Animator anim = ViewAnimationUtils.createCircularReveal(rootLayout, cx, cy, 0f, finalRadius);
        rootLayout.setVisibility(View.VISIBLE);
        anim.start();
    }


    @Override
    public void onLogout() {
        /*
         * if set RESULT_OK, then called finishAffinity(), will caused crash:
         *      IllegalStateException Can not be called to deliver a result
         * set RESULT_CANCELED can solve the problem
         */
        setResult(Activity.RESULT_CANCELED);
        SignOut.signOut(getAppComponent().getDatabase());
        showLoginPage();
    }

    @Override
    public void onRecreate() {
        recreated = true;
        recreate();
    }

    @Override
    protected void bindViews(View root) {
        super.bindViews(root);
        rootLayout = root.findViewById(R.id.root_layout);
    }
}
