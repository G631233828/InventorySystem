try {
  db = db.getSiblingDB('inventory');
  var ids = ['6a334ee686acbc0001a85abb','6a9a1e03c5ad14000137e458'];
  ids.forEach(function(s){
    var d = db.preStock.findOne({_id:ObjectId(s)},{name:1,estimatedInventoryQuantity:1,actualReceiptQuantity:1,status:1});
    if(!d){print('NOT FOUND '+s);return;}
    var diff = d.estimatedInventoryQuantity - d.actualReceiptQuantity;
    print('id='+s+' name='+d.name+' est='+d.estimatedInventoryQuantity+' act='+d.actualReceiptQuantity+' status='+d.status);
    print('   est_prec='+Number(d.estimatedInventoryQuantity).toPrecision(20)+' act_prec='+Number(d.actualReceiptQuantity).toPrecision(20)+' diff='+diff+' diff_prec='+Number(diff).toPrecision(20));
  });
  print('DONE');
} catch(e){ print('ERR '+e); }
