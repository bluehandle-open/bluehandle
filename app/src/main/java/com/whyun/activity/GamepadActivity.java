package com.whyun.activity;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.whyun.IBlueToothConst;
import com.whyun.activity.component.ActivityUtil;
import com.whyun.bluetooth.R;
import com.whyun.event.GamepadTouchHandler;
import com.whyun.event.GravitySteering;
import com.whyun.event.JoystickView;
import com.whyun.util.AppPrefs;

/**
 * 游戏手柄横屏界面。返回首页时连接保持，断开只通过右上角的断开按钮。
 */
public class GamepadActivity extends BaseControlActivity implements IBlueToothConst {

	private GamepadTouchHandler touchHandler;
	private SensorManager sensorManager;
	private Sensor accelerometer;
	private GravitySteering steering;
	private ImageButton btnGravity;
	private ImageButton btnVibrate;
	private ImageButton btnJoystick;
	private JoystickView joystick;
	private TextView tvScheme;

	/** 打开数字摇杆时要隐藏的十字键部件 */
	private static final int[] DPAD_VIEWS = { R.id.pad_up, R.id.pad_down, R.id.pad_left, R.id.pad_right,
			R.id.pad_center };

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_gamepad);

		ViewGroup area = (ViewGroup) findViewById(R.id.gamepad_area);
		touchHandler = new GamepadTouchHandler(area);
		touchHandler.addButton(findViewById(R.id.pad_up), upBtn);
		touchHandler.addButton(findViewById(R.id.pad_down), downBtn);
		touchHandler.addButton(findViewById(R.id.pad_left), leftBtn);
		touchHandler.addButton(findViewById(R.id.pad_right), rightBtn);
		touchHandler.addButton(findViewById(R.id.pad_x), selectGunBtn);
		touchHandler.addButton(findViewById(R.id.pad_y), dropGunBtn);
		touchHandler.addButton(findViewById(R.id.pad_a), fireBtn);
		touchHandler.addButton(findViewById(R.id.pad_b), jumpBtn);
		touchHandler.addButton(findViewById(R.id.pad_select), selectBtn);
		touchHandler.addButton(findViewById(R.id.pad_start), startBtn);
		joystick = (JoystickView) findViewById(R.id.pad_joystick);
		touchHandler.setJoystick(joystick);
		area.setOnTouchListener(touchHandler);

		bindBack(R.id.btn_back);
		tvScheme = (TextView) findViewById(R.id.tv_scheme);
		View btnScheme = findViewById(R.id.btn_scheme);
		btnScheme.setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				startActivity(new Intent(GamepadActivity.this, GamepadSchemeActivity.class));
			}
		});

		btnGravity = (ImageButton) findViewById(R.id.btn_gravity);
		btnGravity.setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				boolean on = !AppPrefs.get(GamepadActivity.this, IMyPreference.ENABLE_GRAVITY, false);
				AppPrefs.put(GamepadActivity.this, IMyPreference.ENABLE_GRAVITY, on);
				// 重力感应会给左右键发"按下 + 松开"，会把摇杆按着的左右键松开，两者只能开一个
				boolean joystickWasOn = on && AppPrefs.get(GamepadActivity.this, IMyPreference.USE_JOYSTICK, false);
				if (joystickWasOn) {
					AppPrefs.put(GamepadActivity.this, IMyPreference.USE_JOYSTICK, false);
				}
				ActivityUtil.toastShow(GamepadActivity.this, getString(!on ? R.string.ui_tilt_steering_off
						: joystickWasOn ? R.string.ui_tilt_steering_on_joystick_off
						: R.string.ui_tilt_steering_on_tilt_your_phone_left_or_right_to_steer));
				applyToggles();
			}
		});
		btnJoystick = (ImageButton) findViewById(R.id.btn_joystick);
		btnJoystick.setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				boolean on = !AppPrefs.get(GamepadActivity.this, IMyPreference.USE_JOYSTICK, false);
				AppPrefs.put(GamepadActivity.this, IMyPreference.USE_JOYSTICK, on);
				boolean gravityWasOn = on && accelerometer != null
						&& AppPrefs.get(GamepadActivity.this, IMyPreference.ENABLE_GRAVITY, false);
				if (on) {
					AppPrefs.put(GamepadActivity.this, IMyPreference.ENABLE_GRAVITY, false);
				}
				ActivityUtil.toastShow(GamepadActivity.this, getString(!on ? R.string.ui_joystick_off
						: gravityWasOn ? R.string.ui_joystick_on_tilt_steering_off : R.string.ui_joystick_on));
				applyToggles();
			}
		});
		btnVibrate = (ImageButton) findViewById(R.id.btn_vibrate);
		btnVibrate.setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				boolean on = !AppPrefs.get(GamepadActivity.this, IMyPreference.USE_SHAKE, false);
				AppPrefs.put(GamepadActivity.this, IMyPreference.USE_SHAKE, on);
				applyToggles();
			}
		});
		findViewById(R.id.btn_disconnect).setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				confirmDisconnect();
			}
		});

		sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
		accelerometer = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
		if (accelerometer == null) {
			btnGravity.setVisibility(View.GONE);
		}
		applyScheme();
	}

	@Override
	protected void onNewIntent(Intent intent) {
		super.onNewIntent(intent);
		applyScheme();// 从键位方案页换了方案回来
	}

	@Override
	protected void onResume() {
		super.onResume();
		if (connection.isConnected()) {
			applyToggles();
		} else {
			applyJoystick();// 没连上时不开传感器，但十字键 / 摇杆的显示仍要对
		}
	}

	@Override
	protected void onPause() {
		touchHandler.releaseAll();// 防止离开界面时电脑端按键卡住
		stopSteering();
		super.onPause();
	}

	@Override
	protected void onDisconnected() {
		touchHandler.releaseAll();
		stopSteering();
	}

	@Override
	protected void onReconnected() {
		applyToggles();// 重新打开重力感应
	}

	private void applyScheme() {
		tvScheme.setText(getString(R.string.current_scheme, GamepadSchemeActivity.applySelectedScheme(this)));
		findViewById(R.id.btn_scheme).setContentDescription(getString(R.string.current_scheme_description, tvScheme.getText()));
	}

	/** 按偏好在十字键和数字摇杆之间切换，两者占同一块位置，同一时间只显示一个 */
	private boolean applyJoystick() {
		boolean on = AppPrefs.get(this, IMyPreference.USE_JOYSTICK, false);
		touchHandler.setJoystickEnabled(on);// 状态变化时会先松开所有按钮
		for (int id : DPAD_VIEWS) {
			findViewById(id).setVisibility(on ? View.INVISIBLE : View.VISIBLE);
		}
		joystick.setVisibility(on ? View.VISIBLE : View.GONE);
		setToggle(btnJoystick, on);
		return on;
	}

	/** 按偏好刷新数字摇杆、重力感应与震动开关的显示和行为 */
	private void applyToggles() {
		boolean vibrate = AppPrefs.get(this, IMyPreference.USE_SHAKE, false);
		touchHandler.setVibrate(vibrate);
		setToggle(btnVibrate, vibrate);

		boolean joystickOn = applyJoystick();
		// 两个偏好万一同时为开（例如旧数据），以摇杆为准
		boolean gravity = !joystickOn && accelerometer != null
				&& AppPrefs.get(this, IMyPreference.ENABLE_GRAVITY, false);
		setToggle(btnGravity, gravity);
		stopSteering();
		if (gravity) {
			steering = new GravitySteering(AppPrefs.get(this, IMyPreference.SENSITIVITY_VOLUME,
					IMyPreference.DEFAULT_SENSITIVITY));
			sensorManager.registerListener(steering, accelerometer, SensorManager.SENSOR_DELAY_GAME);
		}
	}

	private void setToggle(ImageButton button, boolean on) {
		button.setSelected(on);
		ImageViewCompat.setImageTintList(button, ColorStateList.valueOf(ContextCompat.getColor(this, on ? R.color.bh_primary_text : R.color.bh_text_secondary)));
	}

	private void stopSteering() {
		if (steering != null) {
			sensorManager.unregisterListener(steering);
			steering = null;
		}
	}
}
