use super::*;
use jni::{
    JNIEnv,
    objects::{JObject, JString, JValue},
    sys::jint,
};
use std::{
    fs::File,
    os::fd::BorrowedFd,
    panic::{AssertUnwindSafe, catch_unwind},
};

struct AndroidSink<'a, 'local> {
    env: &'a mut JNIEnv<'local>,
    callback: JObject<'local>,
}

impl Sink for AndroidSink<'_, '_> {
    type Output = File;
    fn partial(&mut self) -> Result<Option<Partial>> {
        let raw = self
            .env
            .call_method(&self.callback, "checkpoint", "()Ljava/lang/String;", &[])
            .and_then(|v| v.l())
            .map_err(|_| Failure::Internal)?;
        let text: String = self
            .env
            .get_string(&JString::from(raw))
            .map_err(|_| Failure::Internal)?
            .into();
        let mut fields = text.splitn(3, '|');
        Ok((|| {
            Some(Partial {
                offset: fields.next()?.parse().ok()?,
                kind: fields.next()?.parse().ok()?,
                etag: fields.next()?.to_owned(),
            })
        })())
    }
    fn prepare(&mut self, etag: &str, append: bool) -> Result<()> {
        let tag = self.env.new_string(etag).map_err(|_| Failure::Internal)?;
        self.env
            .call_method(
                &self.callback,
                "prepare",
                "(Ljava/lang/String;Z)V",
                &[JValue::Object(&tag), JValue::Bool(append.into())],
            )
            .map_err(|_| Failure::Internal)?;
        Ok(())
    }
    fn open(&mut self, kind: Kind) -> Result<File> {
        let fd = self
            .env
            .call_method(&self.callback, "open", "(I)I", &[JValue::Int(kind as i32)])
            .and_then(|v| v.i())
            .map_err(|_| Failure::Storage)?;
        if fd < 0 {
            return Err(Failure::Storage);
        }
        // SAFETY: Kotlin holds the ParcelFileDescriptor open until run() returns.
        let owned = unsafe { BorrowedFd::borrow_raw(fd) }
            .try_clone_to_owned()
            .map_err(|_| Failure::Storage)?;
        Ok(File::from(owned))
    }

    fn report(&mut self, bytes: i64, total: i64) -> Result<()> {
        let keep = self
            .env
            .call_method(
                &self.callback,
                "progress",
                "(JJ)Z",
                &[JValue::Long(bytes), JValue::Long(total)],
            )
            .and_then(|v| v.z())
            .map_err(|_| Failure::Internal)?;
        if keep {
            Ok(())
        } else {
            Err(Failure::Cancelled)
        }
    }
}

// Synchronous on one Kotlin IO worker. JNI references never cross threads.
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_nekodl_NativeEngine_run<'local>(
    mut env: JNIEnv<'local>,
    _this: JObject<'local>,
    input: JString<'local>,
    callback: JObject<'local>,
) -> jint {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let text: String = env.get_string(&input).map_err(|_| Failure::Url)?.into();
        let url = parse(&text)?;
        let runtime = tokio::runtime::Builder::new_current_thread()
            .enable_all()
            .build()
            .map_err(|_| Failure::Internal)?;
        runtime.block_on(async {
            let client = client().build().map_err(|_| Failure::Internal)?;
            download(
                &client,
                url,
                &mut AndroidSink {
                    env: &mut env,
                    callback,
                },
            )
            .await
        })
    }));
    match result {
        Ok(Ok(())) => 0,
        Ok(Err(reason)) => reason as jint,
        Err(_) => Failure::Internal as jint,
    }
}
