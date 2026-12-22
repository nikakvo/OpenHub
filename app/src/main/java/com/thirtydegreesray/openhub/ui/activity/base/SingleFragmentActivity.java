

package com.thirtydegreesray.openhub.ui.activity.base;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.fragment.base.BaseFragment;
import com.thirtydegreesray.openhub.util.AppLog;

/**
 * Created by ThirtyDegreesRay on 2017/10/21 10:03:15
 */

public abstract class SingleFragmentActivity<F extends Fragment>
        extends BaseDrawerActivity {

    private F mFragment;
    private final String FRAGMENT_TAG = "mFragment";

    @Override
    protected int getContentView() {
        return R.layout.activity_single_fragment;
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        super.initView(savedInstanceState);
        setToolbarBackEnable();
        Fragment temp = getSupportFragmentManager().findFragmentByTag(FRAGMENT_TAG);
        if(temp == null){
            mFragment = createFragment();
            getSupportFragmentManager()
                    .beginTransaction()
                    .add(R.id.container, mFragment, FRAGMENT_TAG)
                    .commit();
            AppLog.d("SingleFragmentActivity", "temp fragment is null");
        } else {
            mFragment = (F) temp;
            AppLog.d("SingleFragmentActivity", "temp fragment not null");
        }
    }

    protected abstract F createFragment();

    protected F getFragment(){
        return mFragment;
    }

    @Override
    protected void onFragmentAttached(@NonNull Fragment fragment) {
        super.onFragmentAttached(fragment);
        AppLog.d("SingleFragmentActivity", "onAttachFragment");
    }

    @Override
    protected void onToolbarDoubleClick() {
        super.onToolbarDoubleClick();
        if (mFragment instanceof BaseFragment){
            ((BaseFragment)mFragment).scrollToTop();
        }
    }
}
